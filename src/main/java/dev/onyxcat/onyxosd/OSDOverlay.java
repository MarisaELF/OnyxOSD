package dev.onyxcat.onyxosd;

import com.sun.jna.platform.win32.User32;
import com.sun.jna.platform.win32.WinDef.HWND;
import com.sun.jna.platform.win32.WinUser;
import javafx.application.Platform;
import javafx.geometry.Insets;
import javafx.scene.Group;
import javafx.scene.Scene;
import javafx.scene.effect.DropShadow;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.text.TextFlow;
import javafx.stage.Stage;
import javafx.stage.StageStyle;
import java.util.List;

public class OSDOverlay {

    private final Stage osdStage;
    private final VBox container;
    private static final String WINDOW_IDENTITY_TITLE = "OnyxOSD_Overlay_Panel";
    private boolean isNativeHookApplied = false;

    public OSDOverlay() {
        Stage hiddenOwnerStage = new Stage(StageStyle.UTILITY);
        hiddenOwnerStage.setOpacity(0);
        hiddenOwnerStage.setWidth(1);
        hiddenOwnerStage.setHeight(1);
        hiddenOwnerStage.setX(-9999);
        if (PlatformUtil.isWindows()) hiddenOwnerStage.show();

        osdStage = new Stage();
        osdStage.initOwner(hiddenOwnerStage);
        osdStage.initStyle(StageStyle.TRANSPARENT);
        osdStage.setAlwaysOnTop(true);
        osdStage.setX(15);
        osdStage.setY(15);
        osdStage.setTitle(WINDOW_IDENTITY_TITLE);


        container = new VBox(0);
        container.setStyle("-fx-background-color: rgba(0, 0, 0, 0.6); -fx-padding: 8; -fx-background-radius: 6;");
        container.setMouseTransparent(true);

        Group root = new Group(container);

        Scene scene = new Scene(root, 3840, 2160);
        scene.setFill(Color.TRANSPARENT);
        osdStage.setScene(scene);
    }

    public void renderData(List<OSDSection> sections, String fontName, int fontSize, boolean forceBold) {
        Platform.runLater(() -> {
            container.getChildren().clear();

            DropShadow textShadow = new DropShadow(3.0, 1.5, 1.5, Color.BLACK);

            for (OSDSection section : sections) {

                TextFlow headerLine = new TextFlow();
                headerLine.setEffect(textShadow);

                headerLine.setStyle("-fx-padding: 0; -fx-line-spacing: 0;");


                if (container.getChildren().size() > 0) {
                    VBox.setMargin(headerLine, new Insets(4, 0, 0, 0));
                }

                OSDElement headerElement = new OSDElement(section.getTitle(), section.getThemeColor(), true);
                int headerFontSize = fontSize + 6;
                headerLine.getChildren().add(headerElement.toFxText(fontName, headerFontSize, forceBold));
                container.getChildren().add(headerLine);


                for (OSDRow row : section.getRows()) {
                    TextFlow rowLine = new TextFlow();
                    rowLine.setEffect(textShadow);

                    rowLine.setStyle("-fx-padding: 0; -fx-line-spacing: 0;");

                    for (OSDElement element : row.getElements()) {

                        rowLine.getChildren().add(element.toFxText(fontName, fontSize, forceBold));
                    }
                    container.getChildren().add(rowLine);
                }
            }

            if (!osdStage.isShowing()) {
                osdStage.show();
                if (PlatformUtil.isWindows()) applySystemClickThrough();
                if (PlatformUtil.isX11()) LinuxOverlayHelper.applyMouseTransparent(osdStage);
            }
        });
    }

    private void applySystemClickThrough() {
        if (isNativeHookApplied) return;

        new Thread(() -> {
            try { Thread.sleep(150); } catch (InterruptedException ignored) {}

            HWND hwnd = User32.INSTANCE.FindWindow(null, WINDOW_IDENTITY_TITLE);
            if (hwnd != null) {
                int oldStyle = User32.INSTANCE.GetWindowLong(hwnd, WinUser.GWL_EXSTYLE);
                int newStyle = oldStyle | WinUser.WS_EX_TRANSPARENT | WinUser.WS_EX_LAYERED;
                User32.INSTANCE.SetWindowLong(hwnd, WinUser.GWL_EXSTYLE, newStyle);
                isNativeHookApplied = true;
            }
        }).start();
    }

    public void hide() {
        if (osdStage.isShowing()) {
            osdStage.hide();
        }
    }
}