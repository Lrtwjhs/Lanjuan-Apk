package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Pattern;
import java.util.regex.PatternSyntaxException;

/**
 * 搜索词：支持关键词分词、排除词（-前缀）、通配符、正则、拼音首字母。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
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

    public final Mode mode;
    public final String raw;
    public final String text;
    public final String lower;
    public final List<String> tokens;
    public final List<String> excluded;
    public final String letters;
    public final Pattern pattern;
    /** 正则模式下表达式非法（Pattern 编译失败）：UI 据此给明确提示，而非静默按「无结果」处理 */
    public final boolean regexInvalid;

    private SearchQuery(Mode mode, String raw) {
        this.mode = mode;
        this.raw = raw == null ? "" : raw;
        this.text = this.raw.trim();
        this.lower = text.toLowerCase(Locale.ROOT);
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
        String token = current.toString().trim().toLowerCase(Locale.ROOT);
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
                return Pattern.compile(globToRegex(text), Pattern.CASE_INSENSITIVE);
            }
            if (mode == Mode.REGEX && !text.isEmpty()) {
                return Pattern.compile(text, Pattern.CASE_INSENSITIVE);
            }
        } catch (PatternSyntaxException ignored) {
            // 非法表达式视为不匹配，由匹配器回退到字面包含
        }
        return null;
    }

    private static String globToRegex(String glob) {
        StringBuilder sb = new StringBuilder("^");
        for (int i = 0; i < glob.length(); i++) {
            char c = glob.charAt(i);
            if (c == '*') {
                sb.append(".*");
            } else if (c == '?') {
                sb.append('.');
            } else {
                sb.append(Pattern.quote(String.valueOf(c)));
            }
        }
        return sb.append('$').toString();
    }
}
