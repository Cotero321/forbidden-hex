package com.example.akaishi.forbidden.codex;

import java.util.function.IntPredicate;
import java.util.regex.Pattern;

/**
 * 秘典书页折行的避头尾（纯文本逻辑，不依赖客户端，GameTest 可直接验）。
 *
 * <p>以原版按字宽找到的断点为起点。行首标点能放进页边时允许悬挂，否则将断点往前移；
 * 行尾的左括号、左引号和后面的文字放在同一行。
 */
public final class CodexLineBreak {

    /** 不可出现在行首的字符 */
    public static final String NO_HEAD = "。，、．：；！？）］｝〕〉》」』】〗〙’”…‥—～·・々ゝゞー%,.;:!?)]}";
    /** 不可出现在行尾的字符 */
    public static final String NO_TAIL = "（［｛〔〈《「『【〖〘‘“([{";
    /** 行首标点最多悬挂到上一行的个数 */
    public static final int MAX_HANG = 2;
    private static final Pattern TOKEN = Pattern.compile(
            "[\\p{IsLatin}\\p{M}]+(?:[’'_-][\\p{IsLatin}\\p{M}]+)*"
                    + "|[+-]?\\d+(?:\\.\\d+)?(?:[ \\t]*[×xX/][ \\t]*\\d+(?:\\.\\d+)?)*"
                    + "(?:[ \\t]*(?:[\\p{IsLatin}\\p{M}]+|生命值|百分点|理智|源能|分钟|小时|[%％°格秒块点件个级层座页本次刻种]))?");

    private CodexLineBreak() {
    }

    /** 东亚段落按字宽取断点，拉丁文段落仍先按单词取断点。 */
    public static boolean appliesTo(String text) {
        return text.codePoints().mapToObj(Character.UnicodeScript::of).anyMatch(script ->
                script == Character.UnicodeScript.HAN || script == Character.UnicodeScript.HIRAGANA
                        || script == Character.UnicodeScript.KATAKANA || script == Character.UnicodeScript.HANGUL);
    }

    /** 返回当前段落中修正后的 UTF-16 断点。空间不足以满足避头尾时保留原断点。 */
    public static int adjustBreak(String text, int cut, IntPredicate fitsWithHanging) {
        if (cut <= 0 || cut >= text.length()) {
            return cut;
        }

        cut = tokenBoundary(text, cut);
        int next = skipSpaces(text, cut);
        int afterMarks = next;
        while (afterMarks < text.length() && NO_HEAD.indexOf(text.charAt(afterMarks)) >= 0) {
            afterMarks++;
        }
        if (afterMarks > next && afterMarks - next <= MAX_HANG && fitsWithHanging.test(afterMarks)) {
            return afterMarks;
        }

        for (int boundary = cut; boundary > 0; boundary = text.offsetByCodePoints(boundary, -1)) {
            int before = boundary;
            while (before > 0 && text.charAt(before - 1) == ' ') {
                before--;
            }
            next = skipSpaces(text, boundary);
            if (before > 0 && tokenBoundary(text, before) == before
                    && NO_TAIL.indexOf(text.codePointBefore(before)) < 0
                    && (next == text.length() || NO_HEAD.indexOf(text.codePointAt(next)) < 0)) {
                return before;
            }
        }
        return cut;
    }

    private static int tokenBoundary(String text, int cut) {
        var matcher = TOKEN.matcher(text);
        while (matcher.find() && matcher.start() < cut) {
            if (cut < matcher.end() && matcher.start() > 0) return matcher.start();
        }
        return cut;
    }

    public static int skipSpaces(String text, int from) {
        while (from < text.length() && text.charAt(from) == ' ') {
            from++;
        }
        return from;
    }
}
