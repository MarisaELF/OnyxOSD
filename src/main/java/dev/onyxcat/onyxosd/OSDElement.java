package dev.onyxcat.onyxosd;

import javafx.scene.paint.Color;
import javafx.scene.text.Font;
import javafx.scene.text.FontWeight;
import javafx.scene.text.Text;

public class OSDElement {
    private final String text;
    private final Color color;
    private final boolean isBold;

    public OSDElement(String text, Color color, boolean isBold) {
        this.text = text;
        this.color = color;
        this.isBold = isBold;
    }

    public String getText() { return text; }
    public Color getColor() { return color; }


    public Text toFxText(String fontName, int fontSize, boolean forceBold) {
        Text fxText = new Text(text);
        fxText.setFill(color);

        boolean finalBold = this.isBold || forceBold;
        fxText.setFont(Font.font(fontName, finalBold ? FontWeight.BOLD : FontWeight.NORMAL, fontSize));
        return fxText;
    }
}