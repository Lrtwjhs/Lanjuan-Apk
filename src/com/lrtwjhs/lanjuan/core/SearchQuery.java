package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 搜索词：支持关键词分词、排除词（-前缀）、通配符、正则、拼音首字母。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class SearchQuery {

    public enum Mode {
        /** 智能多词：每个词可命中文件名、扩展名、拼音首字母或路径 */
        SMART("智能"),
        CONTAINS("包含"),
        WILDCARD("通配"),
        REGEX("正则"),
        PINYIN_INITIALS("首字母");

        public final String label;

        Mode(String label) {
            this.label = label;
        }
    }

    /** 正则表达式长度上限：超过视为非法，避免用户在搜索框里贴进一坨递归式把 CPU 打死 */
    public static final int MAX_REGEX_LEN = 128;

    public final Mode mode;
    public final String raw;
    public final String text;
    public final String lower;
    public final List<String> tokens;
    public final List<String> excluded;
    public final String letters;
    public final Pattern pattern;
    /** 正则模式下表达式非法（编译失败或超长）：UI 据此给明确提示，而非静默按「无结果」处理 */
    public final boolean regexInvalid;
    /** 该表达式在真实文件上触发过时间预算：整次检索就此收手，不再逐条试错 */
    private volatile boolean poisoned;

    private SearchQuery(Mode mode, String raw) {
        this.mode = mode;
        this.raw = raw == null ? "" : raw;
        this.text = this.raw.trim();
        this.lower = SearchFold.fold(text);
        this.tokens = new ArrayList<>();
        this.excluded = new ArrayList<>();
        tokenize(text, tokens, excluded);
        this.letters = PinyinInitials.lettersOf(text);
        this.pattern = compilePattern(mode, text);
        this.regexInvalid = mode == Mode.REGEX && !text.isEmpty() && this.pattern == null;
    }

    public static SearchQuery of(String raw, Mode mode) {
        return new SearchQuery(mode == null ? Mode.SMART : mode, raw);
    }

    public static SearchQuery smart(String raw) {
        return new SearchQuery(Mode.SMART, raw);
    }

    public boolean empty() {
        return text.isEmpty();
    }

    boolean poisoned() {
        return poisoned;
    }

    void poison() {
        poisoned = true;
    }

    /** 双引号包裹的短语整体成为一个词 */
    private static void tokenize(String source, List<String> tokens, List<String> excluded) {
        StringBuilder current = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < source.length(); i++) {
            char c = source.charAt(i);
            if (c == '"') {
                quoted = !quoted;
                continue;
            }
            if (!quoted && Character.isWhitespace(c)) {
                flush(current, tokens, excluded);
                continue;
            }
            current.append(c);
        }
        flush(current, tokens, excluded);
    }

    private static void flush(StringBuilder current, List<String> tokens, List<String> excluded) {
        if (current.length() == 0) {
            return;
        }
        String token = SearchFold.fold(current.toString().trim());
        current.setLength(0);
        if (token.isEmpty()) {
            return;
        }
        if (token.length() > 1 && token.charAt(0) == '-') {
            excluded.add(token.substring(1));
        } else {
            tokens.add(token);
        }
    }

    private static Pattern compilePattern(Mode mode, String text) {
        try {
            if (mode == Mode.WILDCARD) {
                return Pattern.compile(globToRegex(SearchFold.fold(text)),
                        Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            }
            if (mode == Mode.REGEX && !text.isEmpty()) {
                if (text.length() > MAX_REGEX_LEN) {
                    return null;
                }
                return Pattern.compile(text, Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
            }
        } catch (PatternSyntaxException ignored) {
            // 非法表达式视为不匹配，由匹配器回退到字面包含
        }
        return null;
    }

    /**
     * 通配转正则：连续 {@code *} 先合并成一个。
     *
     * <p>每个 {@code *} 都会转成一段 {@code .*}，连续多个会叠出经典的灾难性回溯
     * （实测 8 个星号匹配 25 字符文件名已要 300ms+）；连续星号语义本来就等价于一个。
     */
    private static String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder("^");
        boolean star = false;
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                if (!star) {
                    sb.append(".*");
                    star = true;
                }
            } else {
                star = false;
                if (c == '?') {
                    sb.append('.');
                } else {
                    sb.append(Pattern.quote(String.valueOf(c)));
                }
            }
        }
        return sb.append('$').toString();
    }
}
