package dev.onyxcat.onyxosd;

import javafx.scene.paint.Color;
import oshi.hardware.CentralProcessor;
import oshi.hardware.CentralProcessor.LogicalProcessor;
import oshi.hardware.HardwareAbstractionLayer;

import java.util.ArrayList;
import java.util.List;

public class CpuLayoutEngine {
    private static final Color CPU_COLOR = Color.web("#DAA520");
    private static final Color GPU_COLOR = Color.web("#00FF7F");
    private static final Color RAM_COLOR = Color.web("#FF8C00");

    private long[][] oldTicks;

    public static class GpuConfigParam {
        public boolean showGpu;
        public boolean showVram;
        public boolean showVramRate;
        public boolean showUsage;
    }

    public static class RamConfigParam {
        public boolean showRam;
        public boolean showUsage;
        public boolean showRate;
    }

    public List<OSDSection> generateCpuSections(CentralProcessor processor,
                                                HardwareAbstractionLayer hal,
                                                boolean showCpu,
                                                boolean isThreadUnit,
                                                boolean showFreq,
                                                boolean showUsage,
                                                boolean fakeCoreLabel,
                                                int cols,
                                                List<GpuConfigParam> gpuParams,
                                                RamConfigParam ramParam) {
        List<OSDSection> sections = new ArrayList<>();


        if (showCpu) {
            double[] load = (oldTicks == null) ? new double[processor.getLogicalProcessorCount()] : processor.getProcessorCpuLoadBetweenTicks(oldTicks);
            oldTicks = processor.getProcessorCpuLoadTicks();

            long[] freqs;
            if (PlatformUtil.isWindows()) {
                freqs = WinApiFreqHelper.getWinApiCpuFrequencies(processor);
            } else if (PlatformUtil.isLinux()) {
                freqs = LinuxFreqHelper.getLinuxCpuFrequencies(processor);
            } else {
                freqs = null;
            }
            if (freqs == null || freqs.length == 0 || freqs[0] == 0) {
                freqs = processor.getCurrentFreq();
            }

            long vendorFreq = processor.getProcessorIdentifier().getVendorFreq();

            int totalPackages = processor.getPhysicalPackageCount();
            int totalThreads = processor.getLogicalProcessorCount();
            int totalCores = processor.getPhysicalProcessorCount();

            int totalTargetUnits = isThreadUnit ? totalThreads : totalCores;
            int unitsPerPackage = totalTargetUnits / totalPackages;

            List<LogicalProcessor> logicalProcessors = processor.getLogicalProcessors();
            String cpuModel = processor.getProcessorIdentifier().getName().trim();

            int globalIndex = 0;
            int threadIndex = 0;

            for (int pkg = 0; pkg < totalPackages; pkg++) {
                String sectionTitle = (totalPackages > 1)
                        ? "CPU#" + (pkg + 1) + " " + cpuModel
                        : "CPU " + cpuModel;

                OSDSection section = new OSDSection(sectionTitle, CPU_COLOR);
                OSDRow currentRow = new OSDRow();
                int colCounter = 0;

                for (int i = 0; i < unitsPerPackage; i++) {
                    String label = (isThreadUnit && !fakeCoreLabel) ? "Thread " + globalIndex : "Core " + globalIndex;

                    double currentLoad = 0.0;
                    long currentFreq = 0;

                    if (isThreadUnit) {
                        currentLoad = load[threadIndex];
                        currentFreq = freqs[threadIndex];
                        threadIndex++;
                    } else {
                        int threadsInThisCore = 0;
                        double sumLoad = 0;
                        long sumFreq = 0;
                        int targetCoreId = logicalProcessors.get(threadIndex).getPhysicalProcessorNumber();

                        while (threadIndex < totalThreads && logicalProcessors.get(threadIndex).getPhysicalProcessorNumber() == targetCoreId) {
                            sumLoad += load[threadIndex];
                            sumFreq += freqs[threadIndex];
                            threadsInThisCore++;
                            threadIndex++;
                        }

                        if (threadsInThisCore > 0) {
                            currentLoad = sumLoad / threadsInThisCore;
                            currentFreq = sumFreq / threadsInThisCore;
                        }
                    }

                    if (currentFreq <= 0) {
                        currentFreq = vendorFreq;
                    }

                    String formattedLabel = String.format("%-11s", label);
                    StringBuilder dataBuilder = new StringBuilder(formattedLabel);

                    if (showFreq) {
                        long freqMHz = currentFreq / 1_000_000L;
                        dataBuilder.append(String.format("%5dMHz ", freqMHz));
                    }

                    if (showUsage) {
                        dataBuilder.append(String.format("%4.0f%%", currentLoad * 100));
                    }

                    dataBuilder.append("    ");
                    currentRow.addElement(new OSDElement(dataBuilder.toString(), CPU_COLOR, false));

                    colCounter++;
                    globalIndex++;

                    if (colCounter >= cols) {
                        section.addRow(currentRow);
                        currentRow = new OSDRow();
                        colCounter = 0;
                    }
                }

                if (colCounter > 0) {
                    section.addRow(currentRow);
                }
                sections.add(section);
            }
        }


        List<WinApiGpuHelper.GpuInfo> gpuInfos;
        if (PlatformUtil.isWindows()) {
            gpuInfos = WinApiGpuHelper.getGpuInfos(hal);
        } else if (PlatformUtil.isLinux()) {
            gpuInfos = LinuxGpuHelper.getGpuInfos(hal);
        } else {
            gpuInfos = new ArrayList<>();
        }
        for (int i = 0; i < gpuInfos.size(); i++) {
            if (i >= gpuParams.size()) break;
            GpuConfigParam param = gpuParams.get(i);
            if (!param.showGpu) continue;

            WinApiGpuHelper.GpuInfo info = gpuInfos.get(i);
            OSDSection gpuSection = new OSDSection(info.gpuName, GPU_COLOR);
            OSDRow gpuRow = new OSDRow();

            StringBuilder sb = new StringBuilder();

            if (param.showUsage) {
                sb.append(String.format("GPU: %3.0f%%    ", info.utilization));
            }
            if (param.showVram || param.showVramRate) {
                long usedVramMB = info.vramUsedBytes / (1024L * 1024L);
                long totalVramMB = info.vramTotalBytes / (1024L * 1024L);
                double vramPercent = (info.vramTotalBytes > 0)
                        ? ((double) info.vramUsedBytes / info.vramTotalBytes) * 100.0
                        : 0.0;

                if (param.showVram && param.showVramRate) {
                    sb.append(String.format("VRAM: %dMB / %dMB (%3.0f%%)    ", usedVramMB, totalVramMB, vramPercent));
                } else if (param.showVram) {
                    sb.append(String.format("VRAM: %dMB / %dMB    ", usedVramMB, totalVramMB));
                } else {
                    sb.append(String.format("VRAM: %3.0f%%    ", vramPercent));
                }
            }

            String gpuText = sb.toString().trim();
            if (!gpuText.isEmpty()) {
                gpuRow.addElement(new OSDElement(gpuText, GPU_COLOR, false));
                gpuSection.addRow(gpuRow);
                sections.add(gpuSection);
            }
        }


        if (ramParam.showRam) {
            OSDSection ramSection = new OSDSection("Memory", RAM_COLOR);
            OSDRow ramRow = new OSDRow();

            long totalRam = hal.getMemory().getTotal();
            long availableRam = hal.getMemory().getAvailable();
            long usedRam = totalRam - availableRam;

            long usedRamMB = usedRam / (1024L * 1024L);
            long totalRamMB = totalRam / (1024L * 1024L);
            double ramPercent = ((double) usedRam / totalRam) * 100.0;

            StringBuilder sb = new StringBuilder("RAM: ");
            if (ramParam.showUsage && ramParam.showRate) {
                sb.append(String.format("%dMB / %dMB (%3.0f%%)", usedRamMB, totalRamMB, ramPercent));
            } else if (ramParam.showUsage) {
                sb.append(String.format("%dMB / %dMB", usedRamMB, totalRamMB));
            } else if (ramParam.showRate) {
                sb.append(String.format("%3.0f%%", ramPercent));
            } else {
                sb.setLength(0);
            }

            String ramText = sb.toString().trim();
            if (!ramText.isEmpty()) {
                ramRow.addElement(new OSDElement(ramText, RAM_COLOR, false));
                ramSection.addRow(ramRow);
                sections.add(ramSection);
            }
        }

        return sections;
    }
}