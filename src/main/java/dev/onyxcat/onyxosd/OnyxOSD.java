package dev.onyxcat.onyxosd;

import javafx.animation.Animation;
import javafx.animation.KeyFrame;
import javafx.animation.Timeline;
import javafx.application.Application;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.geometry.Pos;
import javafx.scene.Scene;
import javafx.scene.control.*;
import javafx.scene.layout.HBox;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.stage.Stage;
import javafx.util.Duration;
import oshi.SystemInfo;
import oshi.hardware.CentralProcessor;
import oshi.hardware.GraphicsCard;
import oshi.hardware.HardwareAbstractionLayer;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public class OnyxOSD extends Application {

    private static final String CONFIG_FILE = "config.properties";

    private HardwareAbstractionLayer hal;
    private final CpuLayoutEngine cpuEngine = new CpuLayoutEngine();
    private final OSDOverlay osdOverlay = new OSDOverlay();


    private CheckBox cpuShow;
    private CheckBox cpuShowFreq, cpuShowUsage, threadAsCoreLabel;
    private RadioButton cpuUnitCore, cpuUnitThread;
    private TextField cpuColsInput;


    private final List<GpuConfigUI> gpuConfigList = new ArrayList<>();


    private CheckBox ramShow;
    private CheckBox ramShowUsage;
    private CheckBox ramShowRate;


    private TextField fontSizeInput;
    private CheckBox fontBoldCheck;

    private Button applyBtn;
    private Label errorLabel;
    private Timeline updateTimeline;

    public static class GpuConfigUI {
        public String gpuName;
        public CheckBox showGpu;
        public CheckBox showVram;
        public CheckBox showVramRate;
        public CheckBox showUsage;

        public GpuConfigUI(String name) {
            this.gpuName = name;
            showGpu = new CheckBox("Show this GPU"); showGpu.setSelected(true);
            showVram = new CheckBox("VRAM size"); showVram.setSelected(true);
            showVramRate = new CheckBox("VRAM %"); showVram.setSelected(true);
            showUsage = new CheckBox("GPU %"); showUsage.setSelected(true);
        }
    }

    public static void main(String[] args) {
        launch(args);
    }

    @Override
    public void start(Stage primaryStage) {
        Platform.setImplicitExit(false);

        SystemInfo si = new SystemInfo();
        hal = si.getHardware();
        CentralProcessor processor = hal.getProcessor();

        VBox root = new VBox(15);
        root.setPadding(new Insets(15));
        root.getStyleClass().add("root");

        VBox configPanel = createConfigPanel();


        loadConfig();


        ScrollPane scrollPane = new ScrollPane(configPanel);
        scrollPane.setFitToWidth(true);
        scrollPane.setPrefHeight(450);
        scrollPane.getStyleClass().add("scroll-pane");

        errorLabel = new Label();
        errorLabel.setTextFill(Color.RED);
        errorLabel.setManaged(false);

        applyBtn = new Button("Launch");
        applyBtn.setPrefWidth(200);
        applyBtn.getStyleClass().add("button-primary");
        applyBtn.setOnAction(e -> startOSD(processor, primaryStage));

        HBox btnBox = new HBox(applyBtn);
        btnBox.setAlignment(Pos.CENTER);

        Label titleLabel = new Label("OnyxOSD Control Panel");
        titleLabel.setStyle("-fx-font-size: 18px; -fx-font-weight: bold; -fx-text-fill: #E6E1E5;");

        root.getChildren().addAll(titleLabel, scrollPane, btnBox, errorLabel);

        Scene scene = new Scene(root, 780, 580);


        applyMaterial3Style(scene);

        primaryStage.setTitle("OnyxOSD Control Panel");
        primaryStage.setScene(scene);


        try {
            primaryStage.getIcons().add(new javafx.scene.image.Image(getClass().getResourceAsStream("/onyxosd.png")));
        } catch (Exception e) {
            System.err.println("Failed to load window icon: " + e.getMessage());
        }

        primaryStage.show();

        primaryStage.setOnCloseRequest(e -> {
            stopOSD();
            Platform.exit();
            System.exit(0);
        });

        setRunningState(false);
        setupSystemTray(primaryStage);
    }

    private VBox createConfigPanel() {
        VBox panel = new VBox(15);
        panel.setPadding(new Insets(5));
        panel.setStyle("-fx-background-color: transparent;");


        Label cpuHeader = new Label("CPU Settings");
        cpuHeader.getStyleClass().add("header-label");
        cpuHeader.setStyle("-fx-text-fill: #DAA520;");

        cpuShow = new CheckBox("Show CPU Information"); cpuShow.setSelected(true);
        cpuShowFreq = new CheckBox("Show Frequency"); cpuShowFreq.setSelected(true);
        cpuShowUsage = new CheckBox("Show Usage"); cpuShowUsage.setSelected(true);
        HBox cpuDisplayBox = new HBox(15, cpuShowFreq, cpuShowUsage);

        ToggleGroup group = new ToggleGroup();
        cpuUnitCore = new RadioButton("By Core"); cpuUnitCore.setToggleGroup(group);
        cpuUnitThread = new RadioButton("By Thread"); cpuUnitThread.setToggleGroup(group); cpuUnitThread.setSelected(true);
        threadAsCoreLabel = new CheckBox("Force 'Core' Label");
        HBox cpuUnitBox = new HBox(15, cpuUnitCore, cpuUnitThread, threadAsCoreLabel);

        cpuColsInput = new TextField("4"); cpuColsInput.setPrefWidth(50);
        HBox cpuLayoutBox = new HBox(10, new Label("Columns:"), cpuColsInput);
        cpuLayoutBox.setAlignment(Pos.CENTER_LEFT);

        VBox cpuSubBox = new VBox(10, cpuDisplayBox, cpuUnitBox, cpuLayoutBox);
        cpuSubBox.disableProperty().bind(cpuShow.selectedProperty().not());

        VBox cpuBox = new VBox(10, cpuHeader, cpuShow, cpuSubBox);
        cpuBox.getStyleClass().add("section-card");
        panel.getChildren().add(cpuBox);


        List<GraphicsCard> cards = hal.getGraphicsCards();
        for (int i = 0; i < cards.size(); i++) {
            GraphicsCard card = cards.get(i);
            String name = card.getName().trim();

            Label gpuHeader = new Label(String.format("GPU #%d Settings (%s)", i, name));
            gpuHeader.getStyleClass().add("header-label");
            gpuHeader.setStyle("-fx-text-fill: #00FF7F;");

            GpuConfigUI gUi = new GpuConfigUI(name);
            gpuConfigList.add(gUi);

            HBox gpuSubCheckLine = new HBox(15, gUi.showVram, gUi.showVramRate, gUi.showUsage);
            gpuSubCheckLine.disableProperty().bind(gUi.showGpu.selectedProperty().not());

            VBox gpuBox = new VBox(8, gpuHeader, gUi.showGpu, gpuSubCheckLine);
            gpuBox.setStyle("-fx-border-color: #00FF7F; -fx-border-width: 1; -fx-border-radius: 12; -fx-padding: 12; -fx-background-color: #25232A; -fx-background-radius: 12;");
            panel.getChildren().add(gpuBox);
        }


        Label ramHeader = new Label("Memory Settings");
        ramHeader.setStyle("-fx-font-weight: bold; -fx-text-fill: #FF8C00;");

        ramShow = new CheckBox("Show Memory Information"); ramShow.setSelected(true);
        ramShowUsage = new CheckBox("RAM Usage (size)"); ramShowUsage.setSelected(true);
        ramShowRate = new CheckBox("RAM %"); ramShowRate.setSelected(true);

        HBox ramSubCheckLine = new HBox(15, ramShowUsage, ramShowRate);
        ramSubCheckLine.disableProperty().bind(ramShow.selectedProperty().not());

        VBox ramBox = new VBox(10, ramHeader, ramShow, ramSubCheckLine);
        ramBox.getStyleClass().add("section-card");
        ramBox.setStyle("-fx-border-color: #FF8C00; -fx-border-width: 1; -fx-border-radius: 12; -fx-padding: 12; -fx-background-color: #25232A; -fx-background-radius: 12;");
        panel.getChildren().add(ramBox);


        Label fontHeader = new Label("Global Font Settings");
        fontHeader.getStyleClass().add("header-label");

        fontSizeInput = new TextField("14"); fontSizeInput.setPrefWidth(50);
        fontBoldCheck = new CheckBox("Global Bold (RTSS Style)"); fontBoldCheck.setSelected(true);
        HBox fontBox = new HBox(15, fontHeader, new Label("Size:"), fontSizeInput, fontBoldCheck);
        fontBox.setAlignment(Pos.CENTER_LEFT);
        fontBox.getStyleClass().add("section-card");
        panel.getChildren().add(fontBox);

        return panel;
    }

    private void startOSD(CentralProcessor processor, Stage primaryStage) {
        errorLabel.setManaged(false);
        errorLabel.setText("");

        int cols, fontSize;
        try {
            cols = Integer.parseInt(cpuColsInput.getText().trim());
            fontSize = Integer.parseInt(fontSizeInput.getText().trim());
        } catch (NumberFormatException ex) {
            showError("Columns and Font Size must be valid integers!");
            return;
        }

        if (cols <= 0) {
            showError("Columns must be greater than 0!");
            return;
        }

        boolean isThread = cpuUnitThread.isSelected();
        boolean isBold = fontBoldCheck.isSelected();


        List<CpuLayoutEngine.GpuConfigParam> gpuParams = new ArrayList<>();
        for (GpuConfigUI gUi : gpuConfigList) {
            CpuLayoutEngine.GpuConfigParam p = new CpuLayoutEngine.GpuConfigParam();
            p.showGpu = gUi.showGpu.isSelected();
            p.showVram = gUi.showVram.isSelected();
            p.showVramRate = gUi.showVramRate.isSelected();
            p.showUsage = gUi.showUsage.isSelected();
            gpuParams.add(p);
        }


        CpuLayoutEngine.RamConfigParam ramParam = new CpuLayoutEngine.RamConfigParam();
        ramParam.showRam = ramShow.isSelected();
        ramParam.showUsage = ramShowUsage.isSelected();
        ramParam.showRate = ramShowRate.isSelected();


        saveConfig();

        if (updateTimeline != null) {
            updateTimeline.stop();
        }

        updateTimeline = new Timeline(new KeyFrame(Duration.millis(1000), e -> {
            List<OSDSection> sections = cpuEngine.generateCpuSections(
                    processor,
                    hal,
                    cpuShow.isSelected(),
                    isThread,
                    cpuShowFreq.isSelected(),
                    cpuShowUsage.isSelected(),
                    threadAsCoreLabel.isSelected(),
                    cols,
                    gpuParams,
                    ramParam
            );
            osdOverlay.renderData(sections, "Consolas", fontSize, isBold);
        }));

        updateTimeline.setCycleCount(Animation.INDEFINITE);
        updateTimeline.play();

        List<OSDSection> initialSections = cpuEngine.generateCpuSections(
                processor, hal, cpuShow.isSelected(), isThread, cpuShowFreq.isSelected(),
                cpuShowUsage.isSelected(), threadAsCoreLabel.isSelected(), cols, gpuParams, ramParam);
        osdOverlay.renderData(initialSections, "Consolas", fontSize, isBold);

        primaryStage.hide();
        setRunningState(true);
    }

    private void stopOSD() {
        if (updateTimeline != null) {
            updateTimeline.stop();
        }
        osdOverlay.hide();
        setRunningState(false);
    }

    private void setRunningState(boolean running) {
        cpuShow.setDisable(running);
        cpuShowFreq.setDisable(running);
        cpuShowUsage.setDisable(running);
        cpuUnitCore.setDisable(running);
        cpuUnitThread.setDisable(running);
        threadAsCoreLabel.setDisable(running);
        cpuColsInput.setDisable(running);

        for (GpuConfigUI gUi : gpuConfigList) {
            gUi.showGpu.setDisable(running);
            gUi.showVram.setDisable(running);
            gUi.showVramRate.setDisable(running);
            gUi.showUsage.setDisable(running);
        }

        ramShow.setDisable(running);
        ramShowUsage.setDisable(running);
        ramShowRate.setDisable(running);

        fontSizeInput.setDisable(running);
        fontBoldCheck.setDisable(running);

        applyBtn.setDisable(running);
    }


    private void setupSystemTray(Stage primaryStage) {
        if (!java.awt.SystemTray.isSupported()) {
            System.err.println("System tray is not supported.");
            return;
        }
        try {
            java.awt.SystemTray tray = java.awt.SystemTray.getSystemTray();

            java.awt.image.BufferedImage trayImage = null;
            try {
                trayImage = javax.imageio.ImageIO.read(getClass().getResourceAsStream("/onyxosd.png"));
            } catch (Exception e) {
                System.err.println("Failed to load custom tray icon, falling back to default icon: " + e.getMessage());

                trayImage = new java.awt.image.BufferedImage(16, 16, java.awt.image.BufferedImage.TYPE_INT_ARGB);
                java.awt.Graphics2D g = trayImage.createGraphics();
                g.setColor(new java.awt.Color(218, 165, 32));
                g.fillRect(0, 0, 16, 16);
                g.setColor(java.awt.Color.BLACK);
                g.drawString("O", 3, 13);
                g.dispose();
            }

            java.awt.TrayIcon trayIcon = new java.awt.TrayIcon(trayImage, "OnyxOSD");
            trayIcon.setImageAutoSize(true);

            // 核心魔法：改用 MouseListener 监听鼠标释放事件（单击）
            trayIcon.addMouseListener(new java.awt.event.MouseAdapter() {
                @Override
                public void mouseReleased(java.awt.event.MouseEvent e) {
                    // 只要按下的是鼠标左键（BUTTON1），就代表是一次完美的单击
                    if (e.getButton() == java.awt.event.MouseEvent.BUTTON1) {
                        Platform.runLater(() -> {
                            stopOSD();             // 停止 OSD 渲染
                            primaryStage.show();   // 呼唤出控制面板
                            primaryStage.toFront(); // 顶到最前
                        });
                    }
                }
            });

            tray.add(trayIcon);
        } catch (Exception e) {
            e.printStackTrace();
        }
    }

    
    private void saveConfig() {
        Properties props = new Properties();
        try {

            props.setProperty("cpu.show", String.valueOf(cpuShow.isSelected()));
            props.setProperty("cpu.showFreq", String.valueOf(cpuShowFreq.isSelected()));
            props.setProperty("cpu.showUsage", String.valueOf(cpuShowUsage.isSelected()));
            props.setProperty("cpu.unitThread", String.valueOf(cpuUnitThread.isSelected()));
            props.setProperty("cpu.threadAsCoreLabel", String.valueOf(threadAsCoreLabel.isSelected()));
            props.setProperty("cpu.cols", cpuColsInput.getText().trim());


            for (GpuConfigUI gUi : gpuConfigList) {
                String cleanName = cleanKey(gUi.gpuName);
                props.setProperty("gpu.show." + cleanName, String.valueOf(gUi.showGpu.isSelected()));
                props.setProperty("gpu.vram." + cleanName, String.valueOf(gUi.showVram.isSelected()));
                props.setProperty("gpu.vramRate." + cleanName, String.valueOf(gUi.showVramRate.isSelected()));
                props.setProperty("gpu.usage." + cleanName, String.valueOf(gUi.showUsage.isSelected()));
            }


            props.setProperty("ram.show", String.valueOf(ramShow.isSelected()));
            props.setProperty("ram.showUsage", String.valueOf(ramShowUsage.isSelected()));
            props.setProperty("ram.showRate", String.valueOf(ramShowRate.isSelected()));


            props.setProperty("font.size", fontSizeInput.getText().trim());
            props.setProperty("font.bold", String.valueOf(fontBoldCheck.isSelected()));

            File file = new File(CONFIG_FILE);
            try (FileOutputStream out = new FileOutputStream(file)) {
                props.store(out, "OnyxOSD Configuration File");
            }
        } catch (Exception e) {
            System.err.println("Failed to save config: " + e.getMessage());
        }
    }

    
    private void loadConfig() {
        File file = new File(CONFIG_FILE);
        if (!file.exists()) {
            return;
        }
        Properties props = new Properties();
        try (FileInputStream in = new FileInputStream(file)) {
            props.load(in);


            cpuShow.setSelected(Boolean.parseBoolean(props.getProperty("cpu.show", "true")));
            cpuShowFreq.setSelected(Boolean.parseBoolean(props.getProperty("cpu.showFreq", "true")));
            cpuShowUsage.setSelected(Boolean.parseBoolean(props.getProperty("cpu.showUsage", "true")));

            boolean isThread = Boolean.parseBoolean(props.getProperty("cpu.unitThread", "true"));
            cpuUnitThread.setSelected(isThread);
            cpuUnitCore.setSelected(!isThread);

            threadAsCoreLabel.setSelected(Boolean.parseBoolean(props.getProperty("cpu.threadAsCoreLabel", "true")));
            cpuColsInput.setText(props.getProperty("cpu.cols", "6"));


            for (GpuConfigUI gUi : gpuConfigList) {
                String cleanName = cleanKey(gUi.gpuName);
                gUi.showGpu.setSelected(Boolean.parseBoolean(props.getProperty("gpu.show." + cleanName, "true")));
                gUi.showVram.setSelected(Boolean.parseBoolean(props.getProperty("gpu.vram." + cleanName, "true")));
                gUi.showVramRate.setSelected(Boolean.parseBoolean(props.getProperty("gpu.vramRate." + cleanName, "true")));
                gUi.showUsage.setSelected(Boolean.parseBoolean(props.getProperty("gpu.usage." + cleanName, "true")));
            }


            ramShow.setSelected(Boolean.parseBoolean(props.getProperty("ram.show", "true")));
            ramShowUsage.setSelected(Boolean.parseBoolean(props.getProperty("ram.showUsage", "true")));
            ramShowRate.setSelected(Boolean.parseBoolean(props.getProperty("ram.showRate", "true")));


            fontSizeInput.setText(props.getProperty("font.size", "14"));
            fontBoldCheck.setSelected(Boolean.parseBoolean(props.getProperty("font.bold", "true")));

        } catch (Exception e) {
            System.err.println("Failed to load config: " + e.getMessage());
        }
    }

    
    private String cleanKey(String name) {
        if (name == null) return "GPU";
        return name.replaceAll("[^a-zA-Z0-9]", "_");
    }

    
    private void applyMaterial3Style(Scene scene) {
        String css = ".root {\n" +
                "    -fx-background-color: #1C1B1F;\n" +
                "}\n" +
                ".label {\n" +
                "    -fx-text-fill: #E6E1E5;\n" +
                "    -fx-font-family: 'Segoe UI', -apple-system, Roboto, sans-serif;\n" +
                "}\n" +
                ".header-label {\n" +
                "    -fx-font-size: 16px;\n" +
                "    -fx-font-weight: bold;\n" +
                "    -fx-text-fill: #D0BCFF;\n" +
                "}\n" +
                ".section-card {\n" +
                "    -fx-background-color: #211F26;\n" +
                "    -fx-background-radius: 12px;\n" +
                "    -fx-border-radius: 12px;\n" +
                "    -fx-border-color: #49454F;\n" +
                "    -fx-border-width: 1px;\n" +
                "    -fx-padding: 16px;\n" +
                "}\n" +
                ".scroll-pane {\n" +
                "    -fx-background-color: transparent;\n" +
                "    -fx-background: transparent;\n" +
                "    -fx-border-color: transparent;\n" +
                "}\n" +
                ".scroll-pane .viewport {\n" +
                "    -fx-background-color: transparent;\n" +
                "}\n" +
                ".scroll-pane .scroll-bar:vertical {\n" +
                "    -fx-background-color: transparent;\n" +
                "    -fx-pref-width: 8px;\n" +
                "}\n" +
                ".scroll-pane .scroll-bar:vertical .thumb {\n" +
                "    -fx-background-color: #49454F;\n" +
                "    -fx-background-radius: 4px;\n" +
                "}\n" +
                ".scroll-pane .scroll-bar:vertical .thumb:hover {\n" +
                "    -fx-background-color: #D0BCFF;\n" +
                "}\n" +
                ".scroll-pane .scroll-bar:vertical .increment-button,\n" +
                ".scroll-pane .scroll-bar:vertical .decrement-button {\n" +
                "    -fx-background-color: transparent;\n" +
                "    -fx-shape: \"\";\n" +
                "    -fx-padding: 0;\n" +
                "}\n" +
                ".button-primary {\n" +
                "    -fx-background-color: #D0BCFF;\n" +
                "    -fx-text-fill: #381E72;\n" +
                "    -fx-font-weight: bold;\n" +
                "    -fx-font-size: 14px;\n" +
                "    -fx-background-radius: 20px;\n" +
                "    -fx-border-radius: 20px;\n" +
                "    -fx-padding: 10px 24px;\n" +
                "    -fx-cursor: hand;\n" +
                "}\n" +
                ".button-primary:hover {\n" +
                "    -fx-background-color: #E8DEF8;\n" +
                "}\n" +
                ".button-primary:pressed {\n" +
                "    -fx-background-color: #BAC3FF;\n" +
                "}\n" +
                ".button-primary:disabled {\n" +
                "    -fx-background-color: #49454F;\n" +
                "    -fx-text-fill: #938F99;\n" +
                "}\n" +
                ".text-field {\n" +
                "    -fx-background-color: #313033;\n" +
                "    -fx-text-fill: #E6E1E5;\n" +
                "    -fx-background-radius: 4px;\n" +
                "    -fx-border-color: transparent;\n" +
                "    -fx-padding: 6px 12px;\n" +
                "}\n" +
                ".text-field:focused {\n" +
                "    -fx-border-color: #D0BCFF;\n" +
                "    -fx-border-width: 0 0 2px 0;\n" +
                "}\n" +
                ".check-box .box {\n" +
                "    -fx-background-color: #313033;\n" +
                "    -fx-border-color: #938F99;\n" +
                "    -fx-border-radius: 4px;\n" +
                "    -fx-background-radius: 4px;\n" +
                "}\n" +
                ".check-box:selected .box {\n" +
                "    -fx-background-color: #D0BCFF;\n" +
                "    -fx-border-color: #D0BCFF;\n" +
                "}\n" +
                ".check-box:selected .mark {\n" +
                "    -fx-background-color: #381E72;\n" +
                "}\n" +
                ".radio-button .radio {\n" +
                "    -fx-background-color: #313033;\n" +
                "    -fx-border-color: #938F99;\n" +
                "    -fx-background-radius: 100px;\n" +
                "    -fx-border-radius: 100px;\n" +
                "}\n" +
                ".radio-button:selected .radio {\n" +
                "    -fx-background-color: #D0BCFF;\n" +
                "    -fx-border-color: #D0BCFF;\n" +
                "}\n" +
                ".radio-button:selected .dot {\n" +
                "    -fx-background-color: #381E72;\n" +
                "}\n";

        try {

            java.io.File tempStyle = java.io.File.createTempFile("onyx_m3_style", ".css");
            tempStyle.deleteOnExit();
            try (java.io.FileWriter writer = new java.io.FileWriter(tempStyle)) {
                writer.write(css);
            }
            scene.getStylesheets().add(tempStyle.toURI().toURL().toExternalForm());
        } catch (Exception e) {
            System.err.println("Failed to apply Material 3 CSS theme: " + e.getMessage());
        }
    }

    private void showError(String msg) {
        errorLabel.setText(msg);
        errorLabel.setManaged(true);
    }
}