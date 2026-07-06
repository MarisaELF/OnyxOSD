package dev.onyxcat.onyxosd;

import com.sun.jna.Native;
import com.sun.jna.Pointer;
import com.sun.jna.Structure;
import com.sun.jna.Union;
import com.sun.jna.ptr.PointerByReference;
import com.sun.jna.win32.StdCallLibrary;
import com.sun.jna.win32.W32APIOptions;
import oshi.hardware.CentralProcessor;
import oshi.hardware.CentralProcessor.LogicalProcessor;

import java.util.ArrayList;
import java.util.List;

public class WinApiFreqHelper {

    private static Pointer hQuery = null;
    private static final List<Pointer> counterHandles = new ArrayList<>();
    private static boolean initialized = false;
    private static boolean initFailed = false;

    public interface Pdh extends StdCallLibrary {
        Pdh INSTANCE = Native.load("pdh", Pdh.class, W32APIOptions.UNICODE_OPTIONS);

        int PdhOpenQueryW(String szDataSource, Pointer dwUserData, PointerByReference phQuery);
        int PdhAddEnglishCounterW(Pointer hQuery, String szFullCounterPath, Pointer dwUserData, PointerByReference phCounter);
        int PdhCollectQueryData(Pointer hQuery);
        int PdhGetFormattedCounterValue(Pointer hCounter, int dwFormat, Pointer lpdwType, PDH_FMT_COUNTERVALUE pValue);
        int PdhCloseQuery(Pointer hQuery);
    }

    public static final int PDH_FMT_DOUBLE = 0x00000200;
    public static final int ERROR_SUCCESS = 0;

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

        @Override
        protected List<String> getFieldOrder() {
            return java.util.Arrays.asList("CStatus", "value");
        }
    }

    public static synchronized long[] getWinApiCpuFrequencies(CentralProcessor processor) {
        if (!System.getProperty("os.name").toLowerCase().contains("win") || processor == null) {
            return null;
        }

        if (initFailed) {
            return null;
        }

        List<LogicalProcessor> logicalProcessors = processor.getLogicalProcessors();
        int totalThreads = logicalProcessors.size();
        long[] freqs = new long[totalThreads];

        long baseSpeedHz = processor.getProcessorIdentifier().getVendorFreq();
        if (baseSpeedHz <= 0) {
            baseSpeedHz = 2195000000L;
        }

        if (!initialized) {
            PointerByReference phQuery = new PointerByReference();
            int status = Pdh.INSTANCE.PdhOpenQueryW(null, null, phQuery);
            if (status != ERROR_SUCCESS) {
                initFailed = true;
                return null;
            }
            hQuery = phQuery.getValue();

            for (int i = 0; i < totalThreads; i++) {
                LogicalProcessor lp = logicalProcessors.get(i);
                int group = lp.getProcessorGroup();
                int index = lp.getProcessorNumber();

                String path = String.format("\\Processor Information(%d,%d)\\%% Processor Performance", group, index);
                PointerByReference phCounter = new PointerByReference();
                status = Pdh.INSTANCE.PdhAddEnglishCounterW(hQuery, path, null, phCounter);

                if (status != ERROR_SUCCESS) {
                    counterHandles.add(null);
                } else {
                    counterHandles.add(phCounter.getValue());
                }
            }

            Pdh.INSTANCE.PdhCollectQueryData(hQuery);
            initialized = true;
            return null;
        }

        int status = Pdh.INSTANCE.PdhCollectQueryData(hQuery);
        if (status == ERROR_SUCCESS) {
            for (int i = 0; i < totalThreads; i++) {
                Pointer hCounter = counterHandles.get(i);
                if (hCounter == null) {
                    freqs[i] = 0;
                    continue;
                }

                PDH_FMT_COUNTERVALUE val = new PDH_FMT_COUNTERVALUE();
                val.value.setType(double.class);

                int fmtStatus = Pdh.INSTANCE.PdhGetFormattedCounterValue(hCounter, PDH_FMT_DOUBLE, null, val);
                if (fmtStatus == ERROR_SUCCESS) {
                    double perfPercent = val.value.doubleValue;
                    freqs[i] = (long) (baseSpeedHz * (perfPercent / 100.0));
                } else {
                    freqs[i] = 0;
                }
            }
        }

        return freqs;
    }
}