package dev.onyxcat.onyxosd;

import oshi.hardware.GraphicsCard;
import oshi.hardware.HardwareAbstractionLayer;
import com.sun.jna.Library;
import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.LongByReference;
import com.sun.jna.ptr.PointerByReference;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

public class LinuxGpuHelper {

    private static final String VENDOR_AMD = "1002";
    private static final String VENDOR_NVIDIA = "10de";
    private static final String VENDOR_INTEL = "8086";

    public static class GpuInfo {
        public String gpuName = "GPU";
        public double utilization = 0.0;
        public long vramUsedBytes = 0;
        public long vramTotalBytes = 0;
    }

    // ------------------------------------------------------------------------
    // NVML (NVIDIA Management Library) JNA interface
    // ------------------------------------------------------------------------
    private interface Nvml extends Library {
        Nvml INSTANCE = loadNvml();

        static Nvml loadNvml() {
            String[] libs = {"nvidia-ml", "nvidia-ml.so.1", "libnvidia-ml.so", "libnvidia-ml.so.1"};
            for (String lib : libs) {
                try {
                    return Native.load(lib, Nvml.class);
                } catch (Throwable ignored) {}
            }
            return null;
        }

        int nvmlInit_v2();
        int nvmlShutdown();
        int nvmlDeviceGetCount(IntByReference count);
        int nvmlDeviceGetHandleByIndex(int index, PointerByReference device);
        int nvmlDeviceGetName(Pointer device, byte[] name, int length);
        int nvmlDeviceGetUtilizationRates(Pointer device, nvmlUtilization_t util);
        int nvmlDeviceGetMemoryInfo(Pointer device, nvmlMemory_t mem);
        int nvmlDeviceGetPciInfo(Pointer device, nvmlPciInfo_t pci);
    }

    @Structure.FieldOrder({"gpu", "memory"})
    public static class nvmlUtilization_t extends Structure {
        public int gpu;
        public int memory;
    }

    @Structure.FieldOrder({"total", "free", "used"})
    public static class nvmlMemory_t extends Structure {
        public long total;
        public long free;
        public long used;
    }

    @Structure.FieldOrder({"busId", "domain", "bus", "device", "pciDeviceId"})
    public static class nvmlPciInfo_t extends Structure {
        public byte[] busId = new byte[32];
        public int domain;
        public int bus;
        public int device;
        public int pciDeviceId;
    }

    // ------------------------------------------------------------------------
    // ROCm SMI (AMD) JNA interface
    // ------------------------------------------------------------------------
    private interface Rsmi extends Library {
        Rsmi INSTANCE = loadRsmi();

        static Rsmi loadRsmi() {
            String[] libs = {
                "/opt/rocm/lib/librocm_smi64.so",
                "librocm_smi64.so",
                "librocm_smi64.so.1.0",
                "librocm_smi64.so.5",
                "librocm_smi64.so.6",
                "librocm_smi64.so.7"
            };
            for (String lib : libs) {
                try {
                    return Native.load(lib, Rsmi.class);
                } catch (Throwable ignored) {}
            }
            return null;
        }

        int rsmi_init(long flags);
        int rsmi_shut_down();
        int rsmi_num_monitor_devices(IntByReference numDevices);
        int rsmi_dev_name_get(int index, byte[] name, long len);
        int rsmi_dev_busy_percent_get(int index, IntByReference percent);
        int rsmi_dev_memory_total_get(int index, int type, LongByReference total);
        int rsmi_dev_memory_usage_get(int index, int type, LongByReference used);
    }

    // ------------------------------------------------------------------------
    // Backends
    // ------------------------------------------------------------------------
    private static final class NvidiaBackend {
        private Nvml nvml;
        private int deviceCount;
        private boolean initialized;

        void init() {
            try {
                nvml = Nvml.INSTANCE;
                if (nvml == null) return;
                int r = nvml.nvmlInit_v2();
                if (r != 0) return;
                IntByReference count = new IntByReference();
                r = nvml.nvmlDeviceGetCount(count);
                if (r != 0) {
                    nvml.nvmlShutdown();
                    return;
                }
                deviceCount = count.getValue();
                initialized = true;
            } catch (Throwable ignored) {}
        }

        boolean fill(GpuInfo info, DrmCardInfo drm, int index) {
            if (!initialized || index >= deviceCount) return false;
            try {
                PointerByReference pref = new PointerByReference();
                int r = nvml.nvmlDeviceGetHandleByIndex(index, pref);
                if (r != 0) return false;
                Pointer device = pref.getValue();

                // name
                byte[] nameBuf = new byte[64];
                r = nvml.nvmlDeviceGetName(device, nameBuf, nameBuf.length);
                if (r == 0) {
                    String name = trimNull(nameBuf);
                    if (!name.isEmpty()) info.gpuName = name;
                }

                // utilization
                nvmlUtilization_t util = new nvmlUtilization_t();
                r = nvml.nvmlDeviceGetUtilizationRates(device, util);
                if (r == 0) info.utilization = util.gpu;

                // memory
                nvmlMemory_t mem = new nvmlMemory_t();
                r = nvml.nvmlDeviceGetMemoryInfo(device, mem);
                if (r == 0) {
                    info.vramTotalBytes = mem.total;
                    info.vramUsedBytes = mem.used;
                }
                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        void shutdown() {
            if (initialized && nvml != null) {
                try {
                    nvml.nvmlShutdown();
                } catch (Throwable ignored) {}
            }
        }
    }

    private static final class AmdBackend {
        private Rsmi rsmi;
        private boolean rsmiAvailable;
        private int rsmiDeviceCount;

        void init() {
            // try ROCm SMI first
            rsmi = Rsmi.INSTANCE;
            if (rsmi != null) {
                try {
                    if (rsmi.rsmi_init(0) == 0) {
                        IntByReference count = new IntByReference();
                        if (rsmi.rsmi_num_monitor_devices(count) == 0) {
                            rsmiDeviceCount = count.getValue();
                            rsmiAvailable = rsmiDeviceCount > 0;
                        }
                    }
                } catch (Throwable ignored) {}
            }
        }

        boolean fill(GpuInfo info, DrmCardInfo drm, int index) {
            // try ROCm SMI first
            if (rsmiAvailable && index < rsmiDeviceCount) {
                if (fillFromRsmi(info, index)) return true;
            }
            // fallback to sysfs
            if (drm != null) {
                return fillFromSysfs(info, drm);
            }
            return false;
        }

        private boolean fillFromRsmi(GpuInfo info, int index) {
            try {
                byte[] nameBuf = new byte[128];
                int r = rsmi.rsmi_dev_name_get(index, nameBuf, nameBuf.length);
                if (r == 0) {
                    String name = trimNull(nameBuf);
                    if (!name.isEmpty()) info.gpuName = name;
                }

                IntByReference percent = new IntByReference();
                r = rsmi.rsmi_dev_busy_percent_get(index, percent);
                if (r == 0) info.utilization = percent.getValue();

                LongByReference total = new LongByReference();
                r = rsmi.rsmi_dev_memory_total_get(index, 0, total); // type = RSMI_MEM_TYPE_VRAM (0)
                if (r == 0) info.vramTotalBytes = total.getValue();

                LongByReference used = new LongByReference();
                r = rsmi.rsmi_dev_memory_usage_get(index, 0, used);
                if (r == 0) info.vramUsedBytes = used.getValue();

                return true;
            } catch (Throwable ignored) {
                return false;
            }
        }

        private boolean fillFromSysfs(GpuInfo info, DrmCardInfo drm) {
            String base = drm.sysfsPath + "/device";
            String busy = readSysfsString(base + "/gpu_busy_percent");
            if (busy != null) {
                try {
                    info.utilization = Double.parseDouble(busy.trim());
                } catch (NumberFormatException ignored) {}
            }

            String vramUsed = readSysfsString(base + "/mem_info_vram_used");
            String vramTotal = readSysfsString(base + "/mem_info_vram_total");
            try {
                if (vramUsed != null) info.vramUsedBytes = Long.parseLong(vramUsed.trim());
                if (vramTotal != null) info.vramTotalBytes = Long.parseLong(vramTotal.trim());
            } catch (NumberFormatException ignored) {}

            // at least we tried
            return true;
        }

        void shutdown() {
            if (rsmi != null) {
                try {
                    rsmi.rsmi_shut_down();
                } catch (Throwable ignored) {}
            }
        }
    }

    private static final class IntelBackend {
        void init() {
            // Nothing to initialize for Intel
        }

        boolean fill(GpuInfo info, DrmCardInfo drm, int index) {
            // Intel sysfs does not expose utilization or VRAM.
            // We could read gt_cur_freq_mhz, but GpuInfo has no field for frequency.
            // So just return true if we have a DRM card match
            return drm != null;
        }

        void shutdown() {}
    }

    // ------------------------------------------------------------------------
    // Static backend instances
    // ------------------------------------------------------------------------
    private static final NvidiaBackend NVIDIA = new NvidiaBackend();
    private static final AmdBackend AMD = new AmdBackend();
    private static final IntelBackend INTEL = new IntelBackend();

    static {
        NVIDIA.init();
        AMD.init();
        INTEL.init();
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            NVIDIA.shutdown();
            AMD.shutdown();
            INTEL.shutdown();
        }));
    }

    // ------------------------------------------------------------------------
    // DRM card info (kept for matching)
    // ------------------------------------------------------------------------
    private static class DrmCardInfo {
        int cardIndex;
        String sysfsPath;
        String vendorId;        // raw string from sysfs (e.g., "0x10de")
        String deviceId;        // raw string from sysfs (e.g., "0x2684")
        String productName;
        String cardName;
        
        // Extract numeric vendor ID for comparison
        String getNumericVendorId() {
            if (vendorId == null) return "";
            String v = vendorId.trim().toLowerCase();
            if (v.startsWith("0x")) {
                return v.substring(2);
            }
            return v;
        }
        
        // Extract numeric device ID for comparison
        String getNumericDeviceId() {
            if (deviceId == null) return "";
            String d = deviceId.trim().toLowerCase();
            if (d.startsWith("0x")) {
                return d.substring(2);
            }
            return d;
        }
    }

    // ------------------------------------------------------------------------
    // Main entry point
    // ------------------------------------------------------------------------
    public static synchronized List<GpuInfo> getGpuInfos(HardwareAbstractionLayer hal) {
        List<GpuInfo> result = new ArrayList<>();
        List<GraphicsCard> oshiCards = hal.getGraphicsCards();
        if (oshiCards == null || oshiCards.isEmpty()) return result;

        // Collect all DRM cards from sysfs
        List<DrmCardInfo> drmCards = collectDrmCards();
        
        // Process each OSHI card
        for (GraphicsCard oshiCard : oshiCards) {
            GpuInfo info = new GpuInfo();
            info.gpuName = oshiCard.getName() != null ? oshiCard.getName().trim() : "Unknown GPU";
            info.vramTotalBytes = oshiCard.getVRam();
            
            // Try to match with a DRM card
            DrmCardInfo matchedDrm = matchOshiToDrm(oshiCard, drmCards);
            
            // Get vendor from OSHI card
            String vendorId = parseVendorId(oshiCard.getVendor());
            
            // Fill metrics based on vendor
            boolean filled = false;
            if (VENDOR_NVIDIA.equals(vendorId)) {
                filled = NVIDIA.fill(info, matchedDrm, findCardIndex(oshiCard, drmCards, VENDOR_NVIDIA));
            } else if (VENDOR_AMD.equals(vendorId)) {
                filled = AMD.fill(info, matchedDrm, findCardIndex(oshiCard, drmCards, VENDOR_AMD));
            } else if (VENDOR_INTEL.equals(vendorId)) {
                filled = INTEL.fill(info, matchedDrm, findCardIndex(oshiCard, drmCards, VENDOR_INTEL));
            }
            
            // If backend failed to fill utilization but we have a DRM match, try sysfs fallback
            if (!filled && matchedDrm != null) {
                fillFromSysfsFallback(info, matchedDrm);
            }
            
            result.add(info);
        }
        
        return result;
    }

    // ------------------------------------------------------------------------
    // Helper methods
    // ------------------------------------------------------------------------
    private static String trimNull(byte[] bytes) {
        int len = 0;
        while (len < bytes.length && bytes[len] != 0) len++;
        return new String(bytes, 0, len).trim();
    }
    
    
    private static List<DrmCardInfo> collectDrmCards() {
        List<DrmCardInfo> cards = new ArrayList<>();
        Path drmDir = Path.of("/sys/class/drm");
        if (!Files.exists(drmDir)) return cards;
        
        try (var stream = Files.list(drmDir)) {
            stream.filter(p -> p.getFileName().toString().matches("card\\d+"))
                  .sorted()
                  .forEach(cardPath -> {
                      try {
                          String vendor = readSysfsString(cardPath + "/device/vendor");
                          if (vendor == null) return;
                          
                          DrmCardInfo info = new DrmCardInfo();
                          info.cardIndex = Integer.parseInt(cardPath.getFileName().toString().substring(4));
                          info.sysfsPath = cardPath.toString();
                          info.vendorId = vendor.trim();
                          info.deviceId = readSysfsString(cardPath + "/device/device");
                          info.productName = readSysfsString(cardPath + "/device/product_name");
                          info.cardName = readSysfsString(cardPath + "/name");
                          cards.add(info);
                      } catch (Exception ignored) {}
                  });
        } catch (Exception ignored) {}
        return cards;
    }
    
    private static DrmCardInfo matchOshiToDrm(GraphicsCard oshiCard, List<DrmCardInfo> drmCards) {
        if (drmCards.isEmpty()) return null;
        
        String oshiVendorId = parseVendorId(oshiCard.getVendor());
        if (oshiVendorId.isEmpty()) return null;
        
        // First try to match by vendor ID
        for (DrmCardInfo drm : drmCards) {
            if (oshiVendorId.equals(drm.getNumericVendorId())) {
                return drm;
            }
        }
        
        return null;
    }
    
    private static int findCardIndex(GraphicsCard oshiCard, List<DrmCardInfo> drmCards, String targetVendor) {
        // This is a simple index based on position in the OSHI list
        // The actual index mapping is handled by the backends
        return 0; // Default to first card of this vendor
    }
    
    private static void fillFromSysfsFallback(GpuInfo info, DrmCardInfo drm) {
        if (drm == null) return;
        
        // Try to read GPU utilization from sysfs
        String busy = readSysfsString(drm.sysfsPath + "/device/gpu_busy_percent");
        if (busy != null) {
            try {
                info.utilization = Double.parseDouble(busy.trim());
            } catch (NumberFormatException ignored) {}
        }
        
        // Try to read VRAM from sysfs
        String vramUsed = readSysfsString(drm.sysfsPath + "/device/mem_info_vram_used");
        String vramTotal = readSysfsString(drm.sysfsPath + "/device/mem_info_vram_total");
        try {
            if (vramUsed != null) info.vramUsedBytes = Long.parseLong(vramUsed.trim());
            if (vramTotal != null) info.vramTotalBytes = Long.parseLong(vramTotal.trim());
        } catch (NumberFormatException ignored) {}
    }

    private static String parseVendorId(String vendor) {
        if (vendor == null) return "";
        int idx = vendor.indexOf("0x");
        if (idx >= 0) {
            int end = vendor.indexOf(')', idx);
            if (end < 0) end = vendor.length();
            return vendor.substring(idx + 2, end).toLowerCase();
        }
        return "";
    }

    private static String parseDeviceId(String deviceId) {
        if (deviceId == null || !deviceId.startsWith("0x")) return "";
        return deviceId.substring(2).toLowerCase();
    }

    private static String readSysfsString(String path) {
        try {
            return Files.readString(Path.of(path)).trim();
        } catch (Exception e) {
            return null;
        }
    }
    
}
