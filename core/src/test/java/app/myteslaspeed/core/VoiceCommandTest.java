package app.myteslaspeed.core;

import static org.junit.Assert.*;
import org.junit.Test;

public class VoiceCommandTest {
    private static void is(String heard, VoiceCommand.Type type, String query) {
        VoiceCommand c = VoiceCommand.parse(heard);
        assertEquals(heard, type, c.type);
        assertEquals(heard, query, c.query);
    }

    @Test public void controls() {
        is("下一首", VoiceCommand.Type.NEXT, "");
        is("下一首歌", VoiceCommand.Type.NEXT, "");
        is("幫我換一首", VoiceCommand.Type.NEXT, "");
        is("上一首", VoiceCommand.Type.PREVIOUS, "");
        is("暫停", VoiceCommand.Type.PAUSE, "");
        is("繼續播放", VoiceCommand.Type.RESUME, "");
        is("播放", VoiceCommand.Type.RESUME, "");
        is("放音樂", VoiceCommand.Type.RESUME, "");
    }

    @Test public void requests() {
        is("播放周杰倫的晴天", VoiceCommand.Type.SEARCH, "周杰倫的晴天");
        is("我想聽告白氣球", VoiceCommand.Type.SEARCH, "告白氣球");
        is("來一首五月天的歌", VoiceCommand.Type.SEARCH, "五月天");
        is("晴天", VoiceCommand.Type.SEARCH, "晴天");
        is("播放開車歌單", VoiceCommand.Type.SEARCH, "開車歌單");
        is("播放我的最愛", VoiceCommand.Type.PLAY_FAVORITES, "");
        is("隨便放一首歌", VoiceCommand.Type.PLAY_FAVORITES, "");
    }

    @Test public void longSongTitleIsNotAControl() {
        // 歌名裡有「停止」也要當點歌，不是暫停。
        is("播放時間停止了的那一天", VoiceCommand.Type.SEARCH, "時間停止了的那一天");
        is("", VoiceCommand.Type.NONE, "");
    }
}
