## 更改内容
### 本分支专注于将原项目移植到Linux，并删除了Windows相关的代码。
* 通过sysfs获取CPU信息和使用情况。
* 参考btop，采用JNA调用NVML或ROCm获取显卡的使用情况。由于Intel显卡情况较为特殊，采用sysfs获取，信息可能不完整或存在偏差。
* 通过JNA调用X11函数，实现OSD窗口的鼠标事件穿透。
* 通过第三方库dorkbox/SystemTray代替AWT的托盘解决了托盘点击无反应的问题。
### 由于JavaFX的限制，部分功能难以实现或可能无法正常工作
* 时至今日，JavaFX仍不支持Wayland，对于Wayland会话则依赖于XWayland运行，其运行效果取决于合成器和XWayland程序。
* 在Xorg和Wayland会话中，均出现OSD窗口紧贴左上角边缘的问题，原因未知。

---
![OnyxOSD Logo](src/main/resources/onyxosd.png)

# OnyxOSD 🚀

[English](#english) | [中文](#中文)

---
<a name="english"></a>
## English

OnyxOSD is a lightweight performance monitoring OSD. It uses a modern, JavaFX-based control panel to monitor and render real-time metrics for CPU, GPU, and RAM. It is compiled directly into a native Windows executable using GraalVM Native Image.

### 🌟 Key Features
* Extreme Multi-threading Support: Perfectly adapted for multi-socket server hardware, allowing hundreds of logical threads to calculate layout metrics concurrently.
* Multi-GPU & VRAM Monitoring: Leveraging deep customization of OSHI, it perfectly supports real-time tracking of utilization, VRAM usage, and percentage for multiple graphics cards.
* Zero-Console Stealth Design: Utilizes underlying Windows GUI subsystem linking for silent startup, completely eliminating the annoying black CMD console window.
* Smooth Tray Interaction: Discards unstable AWT menu items in favor of a more efficient tray mechanism. Single-click the system tray icon to instantly hide the OSD overlay and restore the main control panel.

### 🛠️ Build & Compilation (GraalVM Native Image)

To avoid version compatibility issues with traditional Maven plugins in modern environments, OnyxOSD uses a robust two-stage approach: Tracing Agent + Low-level Micro-linking.

#### Step 1: Build the standard Fat JAR
In the IDEA Maven panel, execute the standard packaging lifecycle:
mvn clean package

#### Step 2: Launch the Dynamic Profiler (Tracing Agent)
Run the `detect.bat` file located in the `native` folder to capture reflection and JNI data required for GraalVM.
*Note: This batch file uses absolute paths; please modify it to match your environment.*

#### Step 3: Final Static Compilation
Open your console, navigate to the project root `\native` directory, and run `native.bat` to generate the complete `OnyxOSD.exe` with your custom icon in `native/target/`.
*Note: This batch file uses absolute paths and is configured for a dual-Xeon Platinum 8276M environment with high thread allocation. Please adjust the thread counts to match your specific hardware.*
---

<a name="中文"></a>
## 中文

OnyxOSD 是一款轻量化的性能监控OSD。它通过基于 JavaFX 构建、具备现代感风格的控制面板来监控并实时渲染 CPU、GPU 以及内存的各项核心指标，并通过 GraalVM Native Image 直接静态编译为原生的 Windows 机器码可执行文件。

### 🌟 核心特性
* 狂暴多线程支持：完美适配多路服务器硬件，允许高达几百个个逻辑线程同时并发计算布局指标。
* 多显卡与显存监控：通过 OSHI 深度定制，完美支持对多张显卡的利用率、显存占用大小及百分比进行实时跟踪。
* 纯净无控制台设计：采用 Windows GUI 子系统底层链接，启动运行悄无声息，彻底告别晃眼的 CMD 黑色背景框。
* 丝滑托盘交互：摒弃不稳定的 AWT 菜单项，采用更高效的托盘机制。在右下角系统托盘图标上轻轻单击左键，即可瞬间隐匿 OSD 悬浮窗并完美还原主控制面板。

### 🛠️ 构建与编译流程 (GraalVM Native Image)

为了避免传统 Maven 插件在现代 Maven 环境中的版本不兼容问题，OnyxOSD 采用最稳健的动态追踪代理（Tracing Agent）+ 底层微链接的双流法进行编译：

#### 第一步：打出常规完全体 JAR 包
在 IDEA 的右侧 Maven 面板中，双击执行标准的生命周期打包：
mvn clean package

#### 第二步：启动动态扫描仪（捕获反射与 JNI）
通过内置的代理机制运行 Jar 包，让 GraalVM 深度捕获 JavaFX 图形渲染器（QuantumToolkit）和底层硬件探针的反射秘籍：
运行native文件夹中的detect.bat（此Bat使用了绝对路径,请自行修改）

#### 第三步：最终静态编译
打开控制台，cd 到项目根目录\native文件夹，直接运行native.bat，即可在 native/target/ 下获得带有圆形橘猫图标、无控制台黑框的完全体 OnyxOSD.exe：
（此Bat使用了绝对路径,请自行修改。同时由于我是在双路Xeon Platinum 8276M上编译的，分配的线程数比较多，请酌情修改）