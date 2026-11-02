package com.lrtwjhs.lanjuan.core;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * 扩展名到文件大类的映射，以及各大类的常见 MIME 提示。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class TypeRegistry {

    private static final Map<String, FileKind> KIND_BY_EXT = new HashMap<>();
    private static final Set<String> IMAGE_EXT = new HashSet<>();
    private static final Set<String> VIDEO_EXT = new HashSet<>();
    private static final Set<String> AUDIO_EXT = new HashSet<>();
    private static final Set<String> APK_EXT = new HashSet<>();
    private static final Set<String> ARCHIVE_EXT = new HashSet<>();
    private static final Set<String> DOC_EXT = new HashSet<>();
    private static final Set<String> CODE_EXT = new HashSet<>();

    static {
        add(FileKind.IMAGE, IMAGE_EXT,
                "jpg", "jpeg", "png", "gif", "bmp", "webp", "heic", "heif", "svg", "ico",
                "tif", "tiff", "raw", "dng", "jfif", "avif", "wbmp");
        add(FileKind.VIDEO, VIDEO_EXT,
                "mp4", "mkv", "avi", "mov", "wmv", "flv", "3gp", "webm", "m4v", "ts",
                "rmvb", "rm", "mpg", "mpeg", "vob", "f4v", "mts", "m2ts");
        add(FileKind.AUDIO, AUDIO_EXT,
                "mp3", "flac", "wav", "aac", "ogg", "m4a", "wma", "ape", "amr", "mid",
                "midi", "opus", "aiff", "dsf", "mka");
        add(FileKind.APK, APK_EXT, "apk", "apks", "xapk", "aab", "apkm");
        add(FileKind.ARCHIVE, ARCHIVE_EXT,
                "zip", "rar", "7z", "tar", "gz", "bz2", "xz", "iso", "jar", "tgz",
                "z", "lz", "lzma", "cab", "war");
        add(FileKind.DOCUMENT, DOC_EXT,
                "pdf", "doc", "docx", "xls", "xlsx", "ppt", "pptx", "txt", "md", "rtf",
                "csv", "epub", "mobi", "azw", "azw3", "odt", "ods", "odp", "html", "htm",
                "xml", "json", "yml", "yaml", "log", "ini", "conf", "properties", "srt",
                "ass", "vtt", "pdfx", "djvu", "pages", "numbers", "key");
        add(FileKind.CODE, CODE_EXT,
                "java", "kt", "kts", "js", "jsx", "ts", "tsx", "py", "c", "h", "cpp",
                "cc", "hpp", "cs", "go", "rs", "php", "rb", "swift", "sh", "bat", "ps1",
                "sql", "lua", "vue", "css", "scss", "less", "dart", "gradle", "cmake", "pro");
    }

    private TypeRegistry() {
    }

    private static void add(FileKind kind, Set<String> set, String... exts) {
        for (String ext : exts) {
            set.add(ext);
            KIND_BY_EXT.put(ext, kind);
        }
    }

    public static String extensionOf(String name) {
        if (name == null) {
            return "";
        }
        int dot = name.lastIndexOf('.');
        if (dot <= 0 || dot == name.length() - 1) {
            return "";
        }
        String ext = name.substring(dot + 1).toLowerCase(Locale.US);
        if (ext.length() > 10 || ext.indexOf('/') >= 0) {
            return "";
        }
        return ext;
    }

    public static FileKind kindOfExtension(String ext) {
        if (ext == null || ext.isEmpty()) {
            return FileKind.OTHER;
        }
        FileKind kind = KIND_BY_EXT.get(ext.toLowerCase(Locale.US));
        return kind == null ? FileKind.OTHER : kind;
    }

    public static boolean isImage(String ext) {
        return IMAGE_EXT.contains(ext);
    }

    public static boolean isVideo(String ext) {
        return VIDEO_EXT.contains(ext);
    }

    public static boolean isAudio(String ext) {
        return AUDIO_EXT.contains(ext);
    }

    public static boolean isApk(String ext) {
        return APK_EXT.contains(ext);
    }

    public static boolean isArchive(String ext) {
        return ARCHIVE_EXT.contains(ext);
    }

    public static boolean isDocument(String ext) {
        return DOC_EXT.contains(ext);
    }

    public static boolean isCode(String ext) {
        return CODE_EXT.contains(ext);
    }

    /** 供分享与「打开方式」使用的宽泛 MIME */
    public static String mimeOf(FileKind kind) {
        switch (kind) {
            case IMAGE:
                return "image/*";
            case VIDEO:
                return "video/*";
            case AUDIO:
                return "audio/*";
            case APK:
                return "application/vnd.android.package-archive";
            case ARCHIVE:
                return "application/zip";
            case DOCUMENT:
                return "application/pdf";
            case CODE:
                return "text/plain";
            case FOLDER:
                return "resource/folder";
            default:
                return "application/octet-stream";
        }
    }

    /** 各大类在图列表中的主色（与界面朱砂/青玉体系一致） */
    public static int colorOf(FileKind kind) {
        switch (kind) {
            case FOLDER:
                return 0xFF3F6C5B;
            case IMAGE:
                return 0xFF4E7A6B;
            case VIDEO:
                return 0xFF7A5E8A;
            case AUDIO:
                return 0xFF8A6A3E;
            case DOCUMENT:
                return 0xFF5B6E8C;
            case ARCHIVE:
                return 0xFF8C6A46;
            case APK:
                return 0xFF3E7A55;
            case CODE:
                return 0xFF6A6A8C;
            default:
                return 0xFF8C948A;
        }
    }
}
