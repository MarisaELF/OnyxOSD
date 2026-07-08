package dev.onyxcat.onyxosd;

import javafx.application.Application;
import javafx.application.Platform;

public class CatOSDApplication {
    public static void main(String[] args) {
        if (PlatformUtil.isWindows() || PlatformUtil.isX11()) Application.launch(OnyxOSD.class,args);
        else {
            System.out.println("Unsupported platform. Exiting...");
            System.exit(1);
        }
    }
}