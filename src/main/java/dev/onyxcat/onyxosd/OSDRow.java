package dev.onyxcat.onyxosd;

import java.util.ArrayList;
import java.util.List;

public class OSDRow {
    private final List<OSDElement> elements = new ArrayList<>();

    public void addElement(OSDElement element) {
        this.elements.add(element);
    }

    public List<OSDElement> getElements() {
        return elements;
    }
    
    public void addSpacing(int spaces) {
        if (spaces > 0) {

            elements.add(new OSDElement(" ".repeat(spaces), null, false));
        }
    }
}