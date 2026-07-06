package dev.onyxcat.onyxosd;

import javafx.scene.paint.Color;
import java.util.ArrayList;
import java.util.List;

public class OSDSection {
    private final String title;
    private final Color themeColor;
    private final List<OSDRow> rows = new ArrayList<>();

    public OSDSection(String title, Color themeColor) {
        this.title = title;
        this.themeColor = themeColor;
    }

    public void addRow(OSDRow row) {
        this.rows.add(row);
    }

    public String getTitle() { return title; }
    public Color getThemeColor() { return themeColor; }
    public List<OSDRow> getRows() { return rows; }
}