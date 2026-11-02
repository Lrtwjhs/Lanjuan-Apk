package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 文件监听事件到索引增量操作的映射（纯 Java，供 JVM 测试）。
 *
 * <p>Linux inotify 的事件是流水账：同一个路径在一次抖动里可能先 CREATE 后 DELETE，
 * 或先 DELETE 又 CREATE 回来。直接逐条执行既浪费又会闪改索引，所以先按路径
 * <b>折叠成最终态</b>再映射成操作——最终不存在的路径给 {@link #OP_REMOVE}
 * （{@code IndexStore.removePath} 自带子树级联，文件与目录通用），最终存在的给
 * {@link #OP_ADD}（文件）或 {@link #OP_ADD_SUBTREE}（整棵目录进来，如外部移动文件夹）。
 * 输出顺序按路径首次出现排序，保证同批事件结果稳定可测。
 *
 * <p>边界约定：操作全部幂等——ADD 对已存在的同路径条目等效于刷新元数据，
 * REMOVE 对不存在的路径是空操作，因此 App 自己的操作触发的回调事件重复处理无副作用。
 *
 * Author: 一苇杭之 · Copyright ©2026 Lrtwjhs
 */
public final class WatchOps {

    /** 监听事件类型（对齐 FileObserver 的常用子集） */
    public static final int EV_CREATE = 1;
    public static final int EV_DELETE = 2;
    public static final int EV_MOVED_FROM = 3;
    public static final int EV_MOVED_TO = 4;
    public static final int EV_CLOSE_WRITE = 5;

    /** 索引操作类型 */
    public static final int OP_ADD = 1;
    public static final int OP_REMOVE = 2;
    public static final int OP_ADD_SUBTREE = 3;

    /** 一条监听事件：parent + name 合成完整路径，dirHint 由处理线程按实体补（删除时实体已不在，恒 false 也可） */
    public static final class Ev {
        public final int type;
        public final String path;
        public final boolean dir;

        public Ev(int type, String path, boolean dir) {
            this.type = type;
            this.path = path == null ? "" : path;
            this.dir = dir;
        }
    }

    /** 一条索引操作 */
    public static final class Op {
        public final int op;
        public final String path;
        public final boolean dir;

        public Op(int op, String path, boolean dir) {
            this.op = op;
            this.path = path;
            this.dir = dir;
        }
    }

    private WatchOps() {
    }

    /** 折叠一批事件：同路径取最终态，映射成操作序列 */
    public static List<Op> map(List<Ev> events) {
        if (events == null || events.isEmpty()) {
            return new ArrayList<>();
        }
        // key=路径；value={type, dir}，最终态。LinkedHashMap 保持首次出现顺序。
        Map<String, int[]> finalState = new LinkedHashMap<>();
        for (Ev ev : events) {
            Integer op = null;
            boolean dir = ev.dir;
            switch (ev.type) {
                case EV_CREATE:
                case EV_MOVED_TO:
                    op = dir ? OP_ADD_SUBTREE : OP_ADD;
                    break;
                case EV_CLOSE_WRITE:
                    op = OP_ADD;
                    break;
                case EV_DELETE:
                case EV_MOVED_FROM:
                    op = OP_REMOVE;
                    break;
                default:
                    break;
            }
            if (op != null) {
                finalState.put(ev.path, new int[]{op, dir ? 1 : 0});
            }
        }
        List<Op> ops = new ArrayList<>(finalState.size());
        for (Map.Entry<String, int[]> e : finalState.entrySet()) {
            int[] state = e.getValue();
            ops.add(new Op(state[0], e.getKey(), state[1] == 1));
        }
        return ops;
    }
}
