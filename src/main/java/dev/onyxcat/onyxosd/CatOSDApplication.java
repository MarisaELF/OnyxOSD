package dev.onyxcat.onyxosd;

import javafx.application.Application;

public class CatOSDApplication {
    public static void main(String[] args) {
        if (System.getenv("DISPLAY") != null) Application.launch(OnyxOSD.class,args);
        else {
            System.out.println("Variable DISPLAY not set. Exiting...");
            System.exit(1);
        }
    }
}