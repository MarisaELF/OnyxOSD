package dev.onyxcat.onyxosd;

import oshi.hardware.CentralProcessor;
import oshi.hardware.CentralProcessor.LogicalProcessor;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public class LinuxFreqHelper {

    public static synchronized long[] getLinuxCpuFrequencies(CentralProcessor processor) {
        if (!PlatformUtil.isLinux() || processor == null) {
            return null;
        }

        List<LogicalProcessor> logicalProcessors = processor.getLogicalProcessors();
        int totalThreads = logicalProcessors.size();
        long[] freqs = new long[totalThreads];

        boolean anySuccess = false;

        for (int i = 0; i < totalThreads; i++) {
            long freq = readScalingCurFreq(i);
            if (freq > 0) {
                freqs[i] = freq;
                anySuccess = true;
            } else {
                freqs[i] = 0;
            }
        }

        if (!anySuccess) {
            return null;
        }

        return freqs;
    }

    private static long readScalingCurFreq(int cpuIndex) {
        try {
            Path path = Path.of("/sys/devices/system/cpu/cpu" + cpuIndex + "/cpufreq/scaling_cur_freq");
            if (Files.exists(path)) {
                String content = Files.readString(path).trim();
                long khz = Long.parseLong(content);
                return khz * 1000L;
            }
        } catch (IOException | NumberFormatException ignored) {
        }

        try {
            Path path = Path.of("/sys/devices/system/cpu/cpu" + cpuIndex + "/cpufreq/cpuinfo_cur_freq");
            if (Files.exists(path)) {
                String content = Files.readString(path).trim();
                long khz = Long.parseLong(content);
                return khz * 1000L;
            }
        } catch (IOException | NumberFormatException ignored) {
        }

        return 0;
    }
}
