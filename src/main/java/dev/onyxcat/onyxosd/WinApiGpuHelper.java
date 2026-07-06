package dev.onyxcat.onyxosd;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.Union;
import com.sun.jna.platform.win32.Advapi32Util;
import com.sun.jna.platform.win32.WinReg;
import com.sun.jna.ptr.IntByReference;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import oshi.hardware.HardwareAbstractionLayer;

import java.util.*;

public class WinApiGpuHelper {

    private static Pointer hQuery = null;
    private static Pointer hGpuCounter = null;
    private static Pointer hVramCounter = null;
    private static boolean initialized = false;
    private static boolean initFailed = false;


    private static final Map<Long, String> registryLuidToNameMap = new HashMap<>();

    public interface Pdh extends StdCallLibrary {
        Pdh INSTANCE = Native.load("pdh", Pdh.class, W32APIOptions.UNICODE_OPTIONS);

        int PdhOpenQueryW(String szDataSource, Pointer dwUserData, PointerByReference phQuery);
        int PdhAddEnglishCounterW(Pointer hQuery, String szFullCounterPath, Pointer dwUserData, PointerByReference phCounter);
        int PdhCollectQueryData(Pointer hQuery);
        int PdhGetFormattedCounterArrayW(Pointer hCounter, int dwFormat, IntByReference lpdwBufferSize, IntByReference lpdwBufferCount, Pointer lpItemBuffer);
        int PdhCloseQuery(Pointer hQuery);
    }

    public static final int PDH_FMT_DOUBLE = 0x00000200;
    public static final int ERROR_SUCCESS = 0;

    @Structure.FieldOrder({"CStatus", "value"})
    public static class PDH_FMT_COUNTERVALUE extends Structure {
        public int CStatus;
        public ValueUnion value;

        public static class ValueUnion extends Union {
            public int longValue;
            public double doubleValue;
            public long largeValue;
            public Pointer AnsiStringValue;
            public Pointer WideStringValue;
        }
    }

    @Structure.FieldOrder({"szName", "FmtValue"})
    public static class PDH_FMT_COUNTERVALUE_ITEM extends Structure {
        public Pointer szName;
        public PDH_FMT_COUNTERVALUE FmtValue;

        public PDH_FMT_COUNTERVALUE_ITEM() {}

        public PDH_FMT_COUNTERVALUE_ITEM(Pointer p) {
            super(p);
            read();
        }
    }

    
    static {
        try {
            String directXKey = "SOFTWARE\\Microsoft\\DirectX";
            if (Advapi32Util.registryKeyExists(WinReg.HKEY_LOCAL_MACHINE, directXKey)) {
                String[] subKeys = Advapi32Util.registryGetKeys(WinReg.HKEY_LOCAL_MACHINE, directXKey);
                for (String guid : subKeys) {
                    String fullPath = directXKey + "\\" + guid;
                    if (Advapi32Util.registryValueExists(WinReg.HKEY_LOCAL_MACHINE, fullPath, "AdapterLuid") &&
                            Advapi32Util.registryValueExists(WinReg.HKEY_LOCAL_MACHINE, fullPath, "Description")) {


                        Object luidObj = Advapi32Util.registryGetValue(WinReg.HKEY_LOCAL_MACHINE, fullPath, "AdapterLuid");
                        long luidValue = 0;
                        if (luidObj instanceof Number) {
                            luidValue = ((Number) luidObj).longValue();
                        } else if (luidObj instanceof byte[]) {

                            byte[] bytes = (byte[]) luidObj;
                            if (bytes.length == 8) {
                                luidValue = 0;
                                for (int i = 7; i >= 0; i--) {
                                    luidValue = (luidValue << 8) | (bytes[i] & 0xFF);
                                }
                            }
                        }


                        String gpuName = Advapi32Util.registryGetStringValue(WinReg.HKEY_LOCAL_MACHINE, fullPath, "Description");

                        if (gpuName != null && luidValue != 0) {
                            registryLuidToNameMap.put(luidValue, gpuName.trim());
                        }
                    }
                }
            }
        } catch (Throwable ignored) {
        }
    }

    
    private static long parseLuidToLong(String name) {
        if (name == null) return 0;
        int idx = name.indexOf("luid_0x");
        if (idx != -1) {
            String sub = name.substring(idx);
            String[] parts = sub.split("_");



            if (parts.length >= 3) {
                try {
                    String highStr = parts[1].replace("0x", "").trim();
                    String lowStr = parts[2].replace("0x", "").trim();


                    if (lowStr.contains("phys")) {
                        lowStr = lowStr.substring(0, lowStr.indexOf("phys"));
                    }
                    if (lowStr.contains("eng")) {
                        lowStr = lowStr.substring(0, lowStr.indexOf("eng"));
                    }
                    lowStr = lowStr.replaceAll("[^0-9a-fA-F]", "");

                    long high = Long.parseLong(highStr, 16);
                    long low = Long.parseLong(lowStr, 16);
                    return (high << 32) | (low & 0xFFFFFFFFL);
                } catch (Exception ignored) {
                }
            }
        }
        return 0;
    }

    
    public static synchronized List<GpuInfo> getGpuInfos(HardwareAbstractionLayer hal) {
        List<GpuInfo> list = new ArrayList<>();
        var cards = hal.getGraphicsCards();
        if (cards == null) return list;


        for (int i = 0; i < cards.size(); i++) {
            var card = cards.get(i);
            GpuInfo info = new GpuInfo();
            info.gpuName = card.getName().trim();
            info.vramTotalBytes = card.getVRam();
            list.add(info);
        }

        if (initFailed) {
            return list;
        }


        if (!initialized) {
            PointerByReference phQuery = new PointerByReference();
            int status = Pdh.INSTANCE.PdhOpenQueryW(null, null, phQuery);
            if (status != ERROR_SUCCESS) {
                initFailed = true;
                return list;
            }
            hQuery = phQuery.getValue();

            PointerByReference phGpu = new PointerByReference();
            status = Pdh.INSTANCE.PdhAddEnglishCounterW(hQuery, "\\GPU Engine(*engtype_3D)\\Utilization Percentage", null, phGpu);
            if (status == ERROR_SUCCESS) {
                hGpuCounter = phGpu.getValue();
            }

            PointerByReference phVram = new PointerByReference();
            status = Pdh.INSTANCE.PdhAddEnglishCounterW(hQuery, "\\GPU Adapter Memory(*)\\Dedicated Usage", null, phVram);
            if (status == ERROR_SUCCESS) {
                hVramCounter = phVram.getValue();
            }

            Pdh.INSTANCE.PdhCollectQueryData(hQuery);
            initialized = true;
            return list;
        }


        int status = Pdh.INSTANCE.PdhCollectQueryData(hQuery);
        if (status == ERROR_SUCCESS) {
            Map<String, Double> nameToUtilization = new HashMap<>();
            Map<String, Long> nameToVramUsed = new HashMap<>();


            if (hGpuCounter != null) {
                IntByReference bufferSize = new IntByReference(0);
                IntByReference bufferCount = new IntByReference(0);
                Pdh.INSTANCE.PdhGetFormattedCounterArrayW(hGpuCounter, PDH_FMT_DOUBLE, bufferSize, bufferCount, null);

                int size = bufferSize.getValue();
                int count = bufferCount.getValue();
                if (size > 0 && count > 0) {
                    com.sun.jna.Memory memory = new com.sun.jna.Memory(size);
                    int arrayStatus = Pdh.INSTANCE.PdhGetFormattedCounterArrayW(hGpuCounter, PDH_FMT_DOUBLE, bufferSize, bufferCount, memory);
                    if (arrayStatus == ERROR_SUCCESS) {
                        PDH_FMT_COUNTERVALUE_ITEM itemRef = new PDH_FMT_COUNTERVALUE_ITEM(memory);
                        PDH_FMT_COUNTERVALUE_ITEM[] items = (PDH_FMT_COUNTERVALUE_ITEM[]) itemRef.toArray(count);
                        for (PDH_FMT_COUNTERVALUE_ITEM item : items) {
                            if (item.FmtValue.CStatus == ERROR_SUCCESS) {
                                String instanceName = item.szName.getWideString(0);
                                long luidLong = parseLuidToLong(instanceName);

                                String realName = registryLuidToNameMap.get(luidLong);
                                if (realName != null) {
                                    double val = item.FmtValue.value.doubleValue;
                                    nameToUtilization.put(realName, nameToUtilization.getOrDefault(realName, 0.0) + val);
                                }
                            }
                        }
                    }
                }
            }


            if (hVramCounter != null) {
                IntByReference bufferSize = new IntByReference(0);
                IntByReference bufferCount = new IntByReference(0);
                Pdh.INSTANCE.PdhGetFormattedCounterArrayW(hVramCounter, PDH_FMT_DOUBLE, bufferSize, bufferCount, null);

                int size = bufferSize.getValue();
                int count = bufferCount.getValue();
                if (size > 0 && count > 0) {
                    com.sun.jna.Memory memory = new com.sun.jna.Memory(size);
                    int arrayStatus = Pdh.INSTANCE.PdhGetFormattedCounterArrayW(hVramCounter, PDH_FMT_DOUBLE, bufferSize, bufferCount, memory);
                    if (arrayStatus == ERROR_SUCCESS) {
                        PDH_FMT_COUNTERVALUE_ITEM itemRef = new PDH_FMT_COUNTERVALUE_ITEM(memory);
                        PDH_FMT_COUNTERVALUE_ITEM[] items = (PDH_FMT_COUNTERVALUE_ITEM[]) itemRef.toArray(count);
                        for (PDH_FMT_COUNTERVALUE_ITEM item : items) {
                            if (item.FmtValue.CStatus == ERROR_SUCCESS) {
                                String instanceName = item.szName.getWideString(0);
                                long luidLong = parseLuidToLong(instanceName);
                                String realName = registryLuidToNameMap.get(luidLong);
                                if (realName != null) {
                                    long val = (long) item.FmtValue.value.doubleValue;
                                    nameToVramUsed.put(realName, nameToVramUsed.getOrDefault(realName, 0L) + val);
                                }
                            }
                        }
                    }
                }
            }


            for (GpuInfo info : list) {
                String oshiName = info.gpuName.toLowerCase().replaceAll("\\s+", "");

                for (Map.Entry<String, Double> entry : nameToUtilization.entrySet()) {
                    String regGpuName = entry.getKey().toLowerCase().replaceAll("\\s+", "");
                    if (oshiName.contains(regGpuName) || regGpuName.contains(oshiName)) {
                        info.utilization = entry.getValue();
                        break;
                    }
                }

                for (Map.Entry<String, Long> entry : nameToVramUsed.entrySet()) {
                    String regGpuName = entry.getKey().toLowerCase().replaceAll("\\s+", "");
                    if (oshiName.contains(regGpuName) || regGpuName.contains(oshiName)) {
                        info.vramUsedBytes = entry.getValue();
                        break;
                    }
                }
            }
        }

        return list;
    }

    public static class GpuInfo {
        public String gpuName = "GPU";
        public double utilization = 0.0;
        public long vramUsedBytes = 0;
        public long vramTotalBytes = 0;
    }
}