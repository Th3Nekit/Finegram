/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package com.th3nekit.finegram.core.ui;

public final class MusicPlayerLayout {
    public static final int LYRICS_BUTTON_WIDTH = 48;
    public static final int SPEED_BUTTON_WIDTH = 56;
    public static final int COMPACT_LYRICS_LEFT = 76;
    public static final int COMPACT_QUEUE_LEFT = COMPACT_LYRICS_LEFT + LYRICS_BUTTON_WIDTH + 8;

    public final int artwork;
    public final int artworkTop;
    public final int panelTop;
    public final int titleTop;
    public final int authorTop;
    public final int seekTop;
    public final int timeTop;
    public final int timeHeight;
    public final int controlsTop;
    public final int toolsTop;
    public final int toolsHeight;
    public final int panelBottom;
    public final int height;
    public final int controlsHeight;
    private final int playSize;
    private final int skipSize;

    private MusicPlayerLayout(int width, int availableHeight, int artwork, int titleHeight, int authorHeight, int timeHeight, int extra) {
        this(width, availableHeight, artwork, titleHeight, authorHeight, timeHeight, extra, 0);
    }

    private MusicPlayerLayout(int width, int availableHeight, int artwork, int titleHeight, int authorHeight, int timeHeight, int extra, int drop) {
        this.artwork = artwork;
        boolean small = width < 360 || availableHeight < 560;
        playSize = width < 320 ? 56 : small ? 64 : 72;
        skipSize = width < 320 ? 48 : small ? 52 : 56;
        controlsHeight = playSize;
        artworkTop = 20 + drop / 2;
        panelTop = artwork + 30 + drop;
        titleTop = panelTop + 20;
        authorTop = titleTop + titleHeight;
        seekTop = authorTop + authorHeight + 4;
        timeTop = seekTop + 42;
        this.timeHeight = timeHeight;
        controlsTop = timeTop + timeHeight + 8;
        toolsTop = controlsTop + controlsHeight + 8;
        toolsHeight = Math.max(48, timeHeight);
        panelBottom = toolsTop + toolsHeight + 16 + extra;
        height = panelBottom + 12;
    }

    private MusicPlayerLayout(int width, int artwork, float font, int extra, int drop, boolean small) {
        this.artwork = artwork;
        playSize = small ? 64 : 80;
        skipSize = playSize;
        controlsHeight = playSize;
        artworkTop = 4 + drop * 2 / 5;
        titleTop = artworkTop + artwork + 24 + drop / 5;
        panelTop = titleTop - 20;
        authorTop = titleTop + (int) Math.ceil(34 * font);
        seekTop = authorTop + (int) Math.ceil(26 * font) + 8;
        timeTop = seekTop + 38;
        timeHeight = Math.max(20, (int) Math.ceil(18 * font));
        controlsTop = timeTop + timeHeight + 16 + drop / 5;
        toolsTop = controlsTop + controlsHeight + 12;
        toolsHeight = 48;
        panelBottom = toolsTop + toolsHeight + 16 + extra;
        height = panelBottom;
    }

    public static MusicPlayerLayout material(int width, int availableHeight, float fontScale, boolean profileActions) {
        if (width < 280 || !Float.isFinite(fontScale) || fontScale <= 0) return null;
        float font = Math.max(1f, fontScale);
        boolean small = width < 340 || availableHeight < 600;
        int extra = profileActions ? 60 : 0;
        int rest = new MusicPlayerLayout(width, 0, font, extra, 0, small).height;
        int artwork = Math.min(Math.min(width - materialInset(width) * 2, 420), Math.max(120, availableHeight - rest));
        int drop = Math.max(0, availableHeight - rest - artwork);
        return new MusicPlayerLayout(width, artwork, font, extra, drop, small);
    }

    public static int materialInset(int width) {
        return Math.max(width < 340 ? 16 : 24, (width - 560) / 2);
    }

    public static MusicPlayerLayout create(int width, int availableHeight, float fontScale, boolean profileActions) {
        return create(width, availableHeight, fontScale, profileActions, false);
    }

    public static MusicPlayerLayout createScrollable(int width, int availableHeight, float fontScale, boolean profileActions) {
        return create(width, availableHeight, fontScale, profileActions, true);
    }

    private static MusicPlayerLayout create(int width, int availableHeight, float fontScale, boolean profileActions, boolean scrollable) {
        if (width < 280 || !Float.isFinite(fontScale) || fontScale <= 0) return null;
        int titleHeight = (int) Math.ceil(32 * Math.max(1f, fontScale));
        int authorHeight = (int) Math.ceil(24 * Math.max(1f, fontScale));
        int timeHeight = Math.max(24, (int) Math.ceil(20 * fontScale));
        int extra = profileActions ? 64 : 0;
        MusicPlayerLayout empty = new MusicPlayerLayout(width, availableHeight, 0, titleHeight, authorHeight, timeHeight, extra);
        int artworkSpace = availableHeight - empty.height - 16;
        if (scrollable) artworkSpace = Math.max(104, artworkSpace);
        int artwork = Math.min(Math.min(width - 56, 380), artworkSpace);
        if (artwork < 104) return null;
        MusicPlayerLayout fitted = new MusicPlayerLayout(width, availableHeight, artwork, titleHeight, authorHeight, timeHeight, extra);
        int drop = scrollable ? availableHeight - fitted.height : 0;
        return drop > 0 ? new MusicPlayerLayout(width, availableHeight, artwork, titleHeight, authorHeight, timeHeight, extra, drop) : fitted;
    }

    public static Compact compact(float fontScale, boolean profileActions) {
        return compact(fontScale, profileActions, 0);
    }

    public static Compact compact(float fontScale, boolean profileActions, int lyricsHeight) {
        return new Compact(Float.isFinite(fontScale) && fontScale > 0 ? Math.max(1f, fontScale) : 1f, profileActions, lyricsHeight);
    }

    public static Compact compactMaterial(float fontScale, boolean profileActions, int lyricsHeight) {
        return new Compact(Float.isFinite(fontScale) && fontScale > 0 ? Math.max(1f, fontScale) : 1f, lyricsHeight, profileActions ? 60 : 0);
    }

    public static int panelSideInset(int width) {
        return width < 320 ? 12 : 20;
    }

    public static int contentSideInset(int width) {
        return panelSideInset(width) + (width < 320 ? 12 : 16);
    }

    public static ToolRow toolRow(int width, int minimumQueueWidth) {
        return toolRow(width, minimumQueueWidth, 0);
    }

    public static ToolRow toolRow(int width, int minimumQueueWidth, int lyricsWidth) {
        int side = contentSideInset(width);
        int optionsWidth = 48;
        int gap = 8;
        int lyricsLeft = side + SPEED_BUTTON_WIDTH + gap;
        int optionsLeft = lyricsLeft + (lyricsWidth > 0 ? lyricsWidth + gap : 0);
        int queueStart = optionsLeft + optionsWidth + gap;
        int inlineQueueWidth = Math.max(0, width - side - queueStart);
        boolean stacked = minimumQueueWidth > inlineQueueWidth;
        int queueLeft = stacked ? side : queueStart;
        int queueWidth = stacked ? Math.max(0, width - side * 2) : inlineQueueWidth;
        return new ToolRow(side, lyricsLeft, optionsLeft, queueLeft, queueWidth, stacked);
    }

    public static final class ToolRow {
        public final int speedLeft;
        public final int lyricsLeft;
        public final int optionsLeft;
        public final int queueLeft;
        public final int queueWidth;
        public final boolean stacked;

        private ToolRow(int speedLeft, int lyricsLeft, int optionsLeft, int queueLeft, int queueWidth, boolean stacked) {
            this.speedLeft = speedLeft;
            this.lyricsLeft = lyricsLeft;
            this.optionsLeft = optionsLeft;
            this.queueLeft = queueLeft;
            this.queueWidth = queueWidth;
            this.stacked = stacked;
        }
    }

    public static final class Compact {
        public final int titleTop;
        public final int titleHeight;
        public final int authorTop;
        public final int authorHeight;
        public final int lyricsTop;
        public final int seekTop;
        public final int timeTop;
        public final int timeHeight;
        public final int controlsTop;
        public final int controlsHeight;
        public final int toolsTop;
        public final int toolsHeight;
        public final int height;

        private Compact(float font, int lyricsHeight, int extra) {
            titleHeight = (int) Math.ceil(24 * font);
            authorHeight = (int) Math.ceil(20 * font);
            int block = Math.max(56, titleHeight + authorHeight);
            titleTop = 20 + (block - titleHeight - authorHeight) / 2;
            authorTop = titleTop + titleHeight;
            lyricsTop = 20 + block;
            seekTop = lyricsTop + lyricsHeight + 4;
            timeTop = seekTop + 38;
            timeHeight = Math.max(20, (int) Math.ceil(18 * font));
            controlsTop = timeTop + timeHeight + 10;
            controlsHeight = 64;
            toolsTop = controlsTop + controlsHeight + 10;
            toolsHeight = 48;
            height = toolsTop + toolsHeight + 16 + extra;
        }

        private Compact(float font, boolean profileActions, int lyricsHeight) {
            titleTop = 20;
            controlsHeight = 66;
            titleHeight = (int) Math.ceil(24 * font);
            authorTop = titleTop + titleHeight + 3;
            authorHeight = (int) Math.ceil(20 * font);
            lyricsTop = authorTop + authorHeight;
            seekTop = lyricsTop + lyricsHeight;
            timeTop = seekTop + 44;
            timeHeight = Math.max(24, (int) Math.ceil(20 * font));
            controlsTop = timeTop + timeHeight + 8;
            toolsTop = controlsTop + 66 + 8;
            toolsHeight = Math.max(48, (int) Math.ceil(22 * font));
            height = toolsTop + toolsHeight + 12 + (profileActions ? 64 : 0);
        }
    }

    public int buttonLeft(int width, int index) {
        int center = width / 2;
        int gap = Math.max(0, (Math.min(width - 56, 440) - playSize - skipSize * 2 - 96) / 4);
        switch (index) {
            case 0: return center + playSize / 2 + skipSize + gap * 2;
            case 1: return center - playSize / 2 - skipSize - gap;
            case 2: return center - playSize / 2;
            case 3: return center + playSize / 2 + gap;
            case 4: return center - playSize / 2 - skipSize - 48 - gap * 2;
            default: throw new IllegalArgumentException();
        }
    }

    public int buttonSize(int index) {
        return index == 2 ? playSize : index == 1 || index == 3 ? skipSize : 48;
    }
}
