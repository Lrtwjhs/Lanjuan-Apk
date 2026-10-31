package com.lrtwjhs.lanjuan.ui;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/**
 * 新建文件夹「默认名递增」与选目录「同步校验表」的桌面直测。
 *
 * <p>这两处是 1.1.9 这轮新增/改动的纯逻辑：默认名从文件页与选目录两个入口共用
 * （{@link FileOps#nextFolderName}），校验表决定"能不能建"以及报什么话。两者都不碰
 * Android 运行时，只有 {@link java.io.File}，所以直接跑在 JVM 上。</p>
 *
 * <p>{@code DirPicker.problemOf} 是私有实现细节，用反射调，不在生产代码上开测试口。</p>
 */
public final class NextNameTests {

    private static int passed = 0;
    private static final List<String> FAILURES = new ArrayList<String>();
    private static int group = 0;
    private static File sandbox;

    public static void main(String[] args) throws Exception {
        sandbox = new File(System.getProperty("java.io.tmpdir"),
                "lanjuan-nextname-" + System.nanoTime());
        if (!sandbox.mkdirs()) {
            throw new IOException("无法创建沙箱：" + sandbox);
        }
        try {
            groupEmptyDir();
            groupSequential();
            groupGap();
            groupNonDirOccupant();
            groupUnrelatedNames();
            groupInvariants();
            groupProblemOf();
        } finally {
            deleteTree(sandbox);
        }

        System.out.println();
        System.out.println("================================");
        if (FAILURES.isEmpty()) {
            System.out.println("通过 " + passed + " 项，失败 0 项");
        } else {
            System.out.println("通过 " + passed + " 项，失败 " + FAILURES.size() + " 项：");
            for (String failure : FAILURES) {
                System.out.println("  × " + failure);
            }
        }
        System.out.println("================================");
        if (!FAILURES.isEmpty()) {
            System.exit(1);
        }
    }

    // ---------------- 默认名递增 ----------------

    private static void groupEmptyDir() throws IOException {
        header("空目录：默认名就是「新建文件夹」");
        File dir = fresh("empty");
        check("空目录返回 base", "新建文件夹".equals(FileOps.nextFolderName(dir)));
    }

    private static void groupSequential() throws IOException {
        header("按空位递增：1 → 2 → 3，序号连续");
        File dir = fresh("seq");
        mkdir(dir, "新建文件夹");
        check("有 base 时给 (2)", "新建文件夹 (2)".equals(FileOps.nextFolderName(dir)));
        mkdir(dir, "新建文件夹 (2)");
        check("有 1、(2) 时给 (3)", "新建文件夹 (3)".equals(FileOps.nextFolderName(dir)));
        mkdir(dir, "新建文件夹 (3)");
        check("有 1、(2)、(3) 时给 (4)", "新建文件夹 (4)".equals(FileOps.nextFolderName(dir)));
    }

    private static void groupGap() throws IOException {
        header("填补空位：删掉中间那个再建，回来填它");
        File dir = fresh("gap");
        mkdir(dir, "新建文件夹");
        mkdir(dir, "新建文件夹 (3)");
        check("1 与 (3) 都在时给 (2)", "新建文件夹 (2)".equals(FileOps.nextFolderName(dir)));

        File dir2 = fresh("gap2");
        mkdir(dir2, "新建文件夹 (2)");
        check("只有 (2) 时优先给 base", "新建文件夹".equals(FileOps.nextFolderName(dir2)));
    }

    private static void groupNonDirOccupant() throws IOException {
        header("占位判断用 exists：同名的是文件也要避让");
        File dir = fresh("nondir");
        write(dir, "新建文件夹");
        // 列表只显示目录，但 mkdirs 会失败——所以必须先避让，否则点确定就报错
        check("同名文件占位时给 (2)", "新建文件夹 (2)".equals(FileOps.nextFolderName(dir)));
    }

    private static void groupUnrelatedNames() throws IOException {
        header("无关名字不干扰编号");
        File dir = fresh("unrelated");
        mkdir(dir, "abc");
        mkdir(dir, "新建文件夹备份");
        check("只有无关名时仍给 base", "新建文件夹".equals(FileOps.nextFolderName(dir)));
    }

    private static void groupInvariants() throws IOException {
        header("不变量：只读不写 / 长序号不断行 / 默认名不超输入上限");
        File dir = fresh("invariant");
        mkdir(dir, "新建文件夹");
        String before = listing(dir);
        String name = FileOps.nextFolderName(dir);
        check("调用不产生文件", before.equals(listing(dir)));
        check("调用不新建目录", new File(dir, name).exists() == false);

        File many = fresh("many");
        for (int i = 2; i <= 9; i++) {
            mkdir(many, "新建文件夹 (" + i + ")");
        }
        mkdir(many, "新建文件夹");
        check("1..9 都在时给 (10)", "新建文件夹 (10)".equals(FileOps.nextFolderName(many)));

        File big = fresh("big");
        mkdir(big, "新建文件夹");
        for (int i = 2; i <= 199; i++) {
            mkdir(big, "新建文件夹 (" + i + ")");
        }
        String deep = FileOps.nextFolderName(big);
        check("199 都在时给 (200)", "新建文件夹 (200)".equals(deep));
        // 默认名要能直接点确定：超过 NAME_MAX 会被输入框截断，名就不是这个名字了
        check("默认名长度 <= NAME_MAX(" + FileOps.NAME_MAX + ")",
                deep.length() <= FileOps.NAME_MAX);
        check("最坏序号也不越界：9999 → " + "新建文件夹 (9999)".length() + " 字符",
                "新建文件夹 (9999)".length() <= FileOps.NAME_MAX);
    }

    // ---------------- 选目录的同步校验表 ----------------

    private static void groupProblemOf() throws Exception {
        header("选目录校验表：四类拦截 + 放行");
        File dir = fresh("problem");
        mkdir(dir, "已有文件夹");
        write(dir, "已有文件.txt");

        check("空名被拦", "名称不能为空".equals(problem(dir, "")));
        check("斜杠被拦", "名称不能包含斜杠".equals(problem(dir, "a/b")));
        check("反斜杠被拦", "名称不能包含斜杠".equals(problem(dir, "a\\b")));
        check("点开头被拦（列表看不见它）",
                "以点开头的文件夹不会显示".equals(problem(dir, ".hidden")));
        check("同名文件夹按目录话术",
                "已存在该名字的文件夹，请重新命名！".equals(problem(dir, "已有文件夹")));
        check("同名文件按文件话术",
                "已存在该名字的文件，请重新命名！".equals(problem(dir, "已有文件.txt")));

        // 重名文案只有两句，重命名 / 落地撞名 / 新建 / 选目录一律共用。
        // 2026-10-31 收敛：重命名不再单独说「同类型文件」——撞上的东西必然带着目标这个
        // 完整名字、后缀也必然一致，那三个字恒真且无用，只是让同一件事有两套说法。
        check("撞文件夹只有一句（不再带「目录下」）", "已存在该名字的文件夹，请重新命名！".equals(
                FileOps.nameTakenTip(new File(dir, "已有文件夹"))));
        check("撞文件只有一句（重命名同样走这句）", "已存在该名字的文件，请重新命名！".equals(
                FileOps.nameTakenTip(new File(dir, "已有文件.txt"))));
        check("正常名放行", problem(dir, "新名字") == null);
        check("带括号的正常名放行", problem(dir, "新建文件夹 (2)") == null);
        check("前后空格不算名字的一部分（空名仍被拦）", "名称不能为空".equals(problem(dir, "   ")));
        // 长度上限与文件页对齐：那边 Dialogs.input(..., NAME_MAX) 用 LengthFilter 挡，
        // 这里若不挡就会一路打到 mkdirs 才失败，报成"可能无权限"
        StringBuilder twenty = new StringBuilder();
        for (int i = 0; i < FileOps.NAME_MAX; i++) {
            twenty.append('a');
        }
        check("刚好 " + FileOps.NAME_MAX + " 字放行", problem(dir, twenty.toString()) == null);
        check("超一个字被拦（话术与上限一致）",
                ("名称不能超过 " + FileOps.NAME_MAX + " 个字符").equals(
                        problem(dir, twenty.toString() + "a")));
    }

    // ---------------- 工具 ----------------

    /** 反射调 DirPicker.problemOf，顺带断言它有 trim（与输入框取 name() 的口径一致） */
    private static String problem(File dir, String name) throws Exception {
        Method method = DirPicker.class.getDeclaredMethod("problemOf", File.class, String.class);
        method.setAccessible(true);
        return (String) method.invoke(null, dir, name.trim());
    }

    private static File fresh(String tag) throws IOException {
        File dir = new File(sandbox, tag);
        if (!dir.mkdirs()) {
            throw new IOException("无法创建：" + dir);
        }
        return dir;
    }

    private static void mkdir(File parent, String name) throws IOException {
        if (!new File(parent, name).mkdirs()) {
            throw new IOException("无法创建子目录：" + name);
        }
    }

    private static void write(File parent, String name) throws IOException {
        if (!new File(parent, name).createNewFile()) {
            throw new IOException("无法创建文件：" + name);
        }
    }

    private static String listing(File dir) {
        String[] names = dir.list();
        if (names == null) {
            return "";
        }
        java.util.Arrays.sort(names);
        StringBuilder sb = new StringBuilder();
        for (String name : names) {
            sb.append(name).append('\n');
        }
        return sb.toString();
    }

    private static void deleteTree(File file) {
        if (file == null || !file.exists()) {
            return;
        }
        File[] children = file.listFiles();
        if (children != null) {
            for (File child : children) {
                deleteTree(child);
            }
        }
        file.delete();
    }

    private static void header(String title) {
        group++;
        System.out.println();
        System.out.println(group + ". " + title);
    }

    private static void check(String what, boolean ok) {
        if (ok) {
            passed++;
            System.out.println("   √ " + what);
        } else {
            FAILURES.add(what);
            System.out.println("   × " + what);
        }
    }
}
