package com.youtubeneo.app.mobile.ui.playback;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class ModernPlayerChromeSpeedTest {
    @Test
    public void presetsMatchReferenceSheet() {
        assertArrayEquals(new float[]{
                0.25f, 0.5f, 0.75f, 1.0f, 1.25f,
                1.5f, 1.75f, 2.0f, 2.5f, 3.0f,
                4.0f, 5.0f, 6.0f, 7.0f, 8.0f,
        }, ModernPlayerChrome.speedPresets(), 0f);
    }

    @Test
    public void speedLabelsUseDecimalComma() {
        assertEquals("1,00x", ModernPlayerChrome.speedValueLabel(1.0f));
        assertEquals("0,25x", ModernPlayerChrome.speedValueLabel(0.25f));
        assertEquals("0,25x", ModernPlayerChrome.speedChipLabel(0.25f));
        assertEquals("0,5x", ModernPlayerChrome.speedChipLabel(0.5f));
        assertEquals("1,0x", ModernPlayerChrome.speedChipLabel(1.0f));
        assertEquals("1,25x", ModernPlayerChrome.speedChipLabel(1.25f));
        assertEquals("2,0x", ModernPlayerChrome.speedChipLabel(2.0f));
        assertEquals("8,0x", ModernPlayerChrome.speedChipLabel(8.0f));
    }
}
