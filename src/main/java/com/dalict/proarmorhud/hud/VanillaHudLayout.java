package com.dalict.proarmorhud.hud;

/**
 * Frame-local snapshot of the actually rendered vanilla bottom HUD geometry.
 *
 * <p>Vanilla {@code Hud.extractHotbarAndDecorations} runs before Meteor's 2D HUD rendering each
 * frame. While it runs, we record the regions of every blit it emits (hotbar, health/food,
 * absorption hearts, air bubbles, vehicle/mount hearts, contextual bars, etc.). Anchored HUD
 * elements can then ask for the top-most vanilla region that overlaps their own horizontal span,
 * instead of guessing from a growing list of player-state conditions or events.</p>
 */
public final class VanillaHudLayout {
    private static final int MAX_REGIONS = 512;

    private static final int[] X0 = new int[MAX_REGIONS];
    private static final int[] Y0 = new int[MAX_REGIONS];
    private static final int[] X1 = new int[MAX_REGIONS];
    private static final int[] Y1 = new int[MAX_REGIONS];

    private static int regionCount;
    private static boolean probing;
    private static int frameWidth;
    private static int frameHeight;

    private VanillaHudLayout() {}

    public static void beginProbe(int width, int height) {
        frameWidth = width;
        frameHeight = height;
        regionCount = 0;
        probing = true;
    }

    public static void endProbe() {
        probing = false;
    }

    /** Called for every vanilla HUD blit while the bottom HUD stack is being extracted. */
    public static void recordBlit(int x0, int y0, int x1, int y1) {
        if (!probing || regionCount >= MAX_REGIONS) return;

        int left = Math.min(x0, x1);
        int top = Math.min(y0, y1);
        int right = Math.max(x0, x1);
        int bottom = Math.max(y0, y1);

        if (right <= left || bottom <= top) return;
        // Ignore off-screen scissor remnants from unrelated draws.
        if (right <= 0 || bottom <= 0 || left >= frameWidth || top >= frameHeight) return;

        X0[regionCount] = left;
        Y0[regionCount] = top;
        X1[regionCount] = right;
        Y1[regionCount] = bottom;
        regionCount++;
    }

    /**
     * Top edge of the highest measured vanilla HUD region that overlaps [left, right).
     *
     * @return the measured top Y; if nothing overlaps in this frame, the screen height (for
     *         example spectator mode where the normal hotbar/health stack is absent).
     */
    public static int topYAbove(int left, int right, int fallbackY) {
        if (right <= left) return fallbackY;

        int top = fallbackY;
        boolean found = false;

        for (int i = 0; i < regionCount; i++) {
            if (X0[i] < right && X1[i] > left && Y0[i] < top) {
                top = Y0[i];
                found = true;
            }
        }

        return found ? top : fallbackY;
    }
}
