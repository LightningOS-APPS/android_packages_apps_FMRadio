/*
 * SPDX-FileCopyrightText: LightningOS
 * SPDX-License-Identifier: Apache-2.0
 */

package com.android.fmradio;

import android.util.Log;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

/**
 * LightningOS: the one place the app talks to the FM chip. On a device with the FM library it
 * forwards to {@link FmNative}. Without it (a Gradle test build on a phone with no FM tuner) it
 * runs a demo tuner with made-up stations, station names and radio text, so the interface can
 * be used and tested anywhere.
 */
final class FmTuner {
    private static final String TAG = "FmTuner";

    /** True when there is no FM library, so the demo tuner is used. */
    static final boolean DEMO;

    static {
        boolean demo;
        try {
            System.loadLibrary("fmjni");
            demo = false;
        } catch (UnsatisfiedLinkError e) {
            demo = true;
            Log.i(TAG, "No FM library, using the demo tuner");
        }
        DEMO = demo;
    }

    private FmTuner() {
    }

    // ---- Demo tuner ------------------------------------------------------------------------

    /** Made-up stations: frequency x10, name (8 characters max, like real RDS) and signal. */
    private static final int[] DEMO_FREQ = {881, 902, 935, 958, 977, 1011, 1036, 1059};
    private static final String[] DEMO_NAME = {
            "Spark FM", "Jazz Cafe", "Talk 24", "Retro 80", "Chill", "Bolt 101", "Night", "News Now",
    };
    private static final int[] DEMO_RSSI = {-62, -70, -55, -74, -66, -48, -78, -58};
    private static final String[][] DEMO_TEXT = {
            {"Now playing: Electric Feel", "Up next: Summer Lights", "Spark FM - all hits"},
            {"Smooth jazz all night", "Now playing: Blue in Green", "Jazz Cafe 90.2"},
            {"Talk 24: the morning debate", "Call in on 0800 000 000", "News at the top of the hour"},
            {"Retro 80: Take on Me", "Non-stop 80s classics", "Retro 80 - 95.8 FM"},
            {"Chill: lo-fi beats to relax to", "Rainy day mix", "Chill 97.7"},
            {"Bolt 101: Lightning Mix", "The hottest tracks first", "Bolt 101.1 FM"},
            {"Night Drive: synthwave", "Neon roads till dawn", "Night 103.6"},
            {"News Now: headlines every 30 min", "Weather: mild and dry", "Travel: roads are clear"},
    };

    private static int sDemoStation = 1011;
    private static boolean sDemoMuted;
    private static long sDemoTunedAt;

    private static int demoIndex(int station) {
        for (int i = 0; i < DEMO_FREQ.length; i++) {
            if (DEMO_FREQ[i] == station) return i;
        }
        return -1;
    }

    private static void pause(long ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException ignored) {
            Thread.currentThread().interrupt();
        }
    }

    private static void demoTune(float frequency) {
        sDemoStation = Math.round(frequency * 10);
        sDemoTunedAt = System.currentTimeMillis();
    }

    // ---- The API the service uses ------------------------------------------------------------

    static boolean openDev() {
        return DEMO || FmNative.openDev();
    }

    static boolean closeDev() {
        return DEMO || FmNative.closeDev();
    }

    static boolean powerUp(float frequency) {
        if (!DEMO) return FmNative.powerUp(frequency);
        pause(300);
        demoTune(frequency);
        return true;
    }

    static boolean powerDown(int type) {
        return DEMO || FmNative.powerDown(type);
    }

    static boolean tune(float frequency) {
        if (!DEMO) return FmNative.tune(frequency);
        pause(120);
        demoTune(frequency);
        return true;
    }

    /** Next or previous demo station from [frequency], wrapping round the band. */
    static float seek(float frequency, boolean isUp) {
        if (!DEMO) return FmNative.seek(frequency, isUp);
        pause(600);
        final int from = Math.round(frequency * 10);
        int found = isUp ? DEMO_FREQ[0] : DEMO_FREQ[DEMO_FREQ.length - 1];
        if (isUp) {
            for (int f : DEMO_FREQ) {
                if (f > from) {
                    found = f;
                    break;
                }
            }
        } else {
            for (int i = DEMO_FREQ.length - 1; i >= 0; i--) {
                if (DEMO_FREQ[i] < from) {
                    found = DEMO_FREQ[i];
                    break;
                }
            }
        }
        demoTune(found / 10f);
        return found / 10f;
    }

    static short[] autoScan() {
        if (!DEMO) return FmNative.autoScan();
        pause(2500); // a real scan takes a few seconds
        final short[] stations = new short[DEMO_FREQ.length];
        for (int i = 0; i < DEMO_FREQ.length; i++) stations[i] = (short) DEMO_FREQ[i];
        return stations;
    }

    static boolean stopScan() {
        return DEMO || FmNative.stopScan();
    }

    static int setRds(boolean on) {
        return DEMO ? 0 : FmNative.setRds(on);
    }

    /** Station name and radio text events while tuned to a demo station. */
    static short readRds() {
        if (!DEMO) return FmNative.readRds();
        pause(400);
        // RDS takes a moment to come through after tuning
        if (demoIndex(sDemoStation) < 0 || System.currentTimeMillis() - sDemoTunedAt < 1200) {
            return 0;
        }
        return (short) (0x0008 | 0x0040); // program name + radio text
    }

    static byte[] getPs() {
        if (!DEMO) return FmNative.getPs();
        final int i = demoIndex(sDemoStation);
        return i < 0 ? new byte[0] : DEMO_NAME[i].getBytes(StandardCharsets.US_ASCII);
    }

    /** Radio text that changes every few seconds, like a now-playing feed. */
    static byte[] getLrText() {
        if (!DEMO) return FmNative.getLrText();
        final int i = demoIndex(sDemoStation);
        if (i < 0) return new byte[0];
        final String[] lines = DEMO_TEXT[i];
        final int line = (int) ((System.currentTimeMillis() / 6000) % lines.length);
        return lines[line].getBytes(StandardCharsets.US_ASCII);
    }

    static short activeAf() {
        return DEMO ? (short) sDemoStation : FmNative.activeAf();
    }

    static int setMute(boolean mute) {
        if (!DEMO) return FmNative.setMute(mute);
        sDemoMuted = mute;
        return 0;
    }

    static int isRdsSupport() {
        return DEMO ? 1 : FmNative.isRdsSupport();
    }

    static int switchAntenna(int antenna) {
        return DEMO ? 0 : FmNative.switchAntenna(antenna);
    }

    /** Signal strength in dBm (-100 weak … -40 strong); noise between stations. */
    static int readRssi() {
        if (!DEMO) return FmNative.readRssi();
        final int i = demoIndex(sDemoStation);
        final int jitter = (int) (Math.random() * 6) - 3;
        return (i < 0 ? -96 : DEMO_RSSI[i]) + jitter;
    }

    @SuppressWarnings("unused")
    static String describe() {
        return DEMO ? "demo " + Arrays.toString(DEMO_FREQ) + (sDemoMuted ? " muted" : "") : "FM chip";
    }
}
