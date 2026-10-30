package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 检索入口：先过滤条件，再匹配打分，最后按相关度或指定规则排序。
 *
 * <p>支持流式外抛（search 带 sink 的重载）：扫描途中每攒够 {@link #PARTIAL_BATCH}
 * 条命中就把快照回调给调用方，让大库首字也能「首批即现」，不必等全量扫完——
 * 外抛的是磁盘序的未排序快照，相关度排序仍只在全量扫完后做一次。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class SearchEngine {

    private SearchEngine() {
    }

    /** 流式外抛：每攒够一批命中回调一次，快照为磁盘序、未排序 */
    public interface StreamSink {
        void onPartial(List<SearchHit> snapshot, int total);
    }

    /**
     * 常开文件权重：只用于相关度 <b>同分</b> 时的先后，不并入 score。
     * 回调在检索线程上，实现须无锁或轻量。
     */
    public interface Boost {
        int weightOf(String path);
    }

    /** 每攒多少条命中考虑外抛一次 */
    private static final int PARTIAL_BATCH = 200;
    /** 两次外抛的最小间隔（毫秒）：扫描很快时避免高频回调把 UI 线程刷爆 */
    private static final long PARTIAL_GAP_MS = 80;
    /** 扫描途中每多少条检查一次取消令牌：512 条约一两毫秒，够快让位又不拖慢主循环 */
    public static final int TOKEN_CHECK_EVERY = 512;

    public static List<SearchHit> search(List<FileEntry> source, SearchQuery query,
                                         FileFilterSpec filter, SortSpec sort,
                                         boolean relevanceFirst, int limit) {
        return search(source, query, filter, sort, relevanceFirst, limit, null, null, null);
    }

    /**
     * 带流式外抛的检索。sink 在执行检索的线程上回调（调用方自行切 UI 线程），
     * 传 null 即退化为一次性全量检索。返回值始终是排序、限量后的最终结果。
     */
    public static List<SearchHit> search(List<FileEntry> source, SearchQuery query,
                                         FileFilterSpec filter, SortSpec sort,
                                         boolean relevanceFirst, int limit, StreamSink sink) {
        return search(source, query, filter, sort, relevanceFirst, limit, sink, null, null);
    }

    /**
     * 带取消令牌与常开加权的检索。令牌在扫描途中被取消时立即返回已收集的命中
     * （部分、未排序），调用方须按自身 generation 丢弃；boost 只参与同分次序。
     */
    public static List<SearchHit> search(List<FileEntry> source, SearchQuery query,
                                         FileFilterSpec filter, SortSpec sort,
                                         boolean relevanceFirst, int limit, StreamSink sink,
                                         SearchToken token, Boost boost) {
        List<SearchHit> hits = new ArrayList<>();
        if (source == null || source.isEmpty()) {
            return hits;
        }
        // 进来前就已作废：一条都不用扫
        if (token != null && token.isStale()) {
            return hits;
        }
        // 首批命中立即外抛（不等 200 条），后续按批次与时间间隔双节流
        int nextPartialAt = 1;
        long lastPostAt = 0;
        int sinceCheck = 0;
        for (FileEntry entry : source) {
            if (token != null && ++sinceCheck >= TOKEN_CHECK_EVERY) {
                sinceCheck = 0;
                if (token.isStale()) {
                    return hits;
                }
            }
            if (filter != null && !filter.accept(entry)) {
                continue;
            }
            SearchHit hit = SearchMatcher.match(query, entry);
            if (hit != null) {
                // 常开权重只挂在命中项上，未命中的条目不做一次 Map 查询
                if (boost != null) {
                    int weight = boost.weightOf(entry.path);
                    if (weight != 0) {
                        hit = new SearchHit(hit.entry, hit.score, hit.ranges,
                                hit.viaPinyin, hit.viaPath, weight);
                    }
                }
                hits.add(hit);
                if (sink != null && hits.size() >= nextPartialAt
                        && System.currentTimeMillis() - lastPostAt >= PARTIAL_GAP_MS) {
                    lastPostAt = System.currentTimeMillis();
                    nextPartialAt = hits.size() + PARTIAL_BATCH;
                    sink.onPartial(new ArrayList<>(hits), hits.size());
                }
            }
        }
        // 扫完但已被取消：别白排一次序
        if (token != null && token.isStale()) {
            return hits;
        }
        final SortSpec spec = sort == null ? SortSpec.DEFAULT : sort;
        final Comparator<FileEntry> bySpec = spec.comparator();
        if (relevanceFirst && query != null && !query.empty()) {
            Collections.sort(hits, new Comparator<SearchHit>() {
                @Override
                public int compare(SearchHit a, SearchHit b) {
                    int cmp = Integer.compare(b.score, a.score);
                    if (cmp != 0) {
                        return cmp;
                    }
                    // 同分才看常开权重：刚打开过的排前面，但绝不越到更高档位之上
                    cmp = Integer.compare(b.boost, a.boost);
                    if (cmp != 0) {
                        return cmp;
                    }
                    return bySpec.compare(a.entry, b.entry);
                }
            });
        } else {
            Collections.sort(hits, new Comparator<SearchHit>() {
                @Override
                public int compare(SearchHit a, SearchHit b) {
                    return bySpec.compare(a.entry, b.entry);
                }
            });
        }
        if (limit > 0 && hits.size() > limit) {
            return new ArrayList<>(hits.subList(0, limit));
        }
        return hits;
    }

    /** 目录内直接列出（不做匹配），供浏览页使用 */
    public static List<FileEntry> filterAndSort(List<FileEntry> source, FileFilterSpec filter,
                                                SortSpec sort) {
        List<FileEntry> result = new ArrayList<>();
        if (source == null) {
            return result;
        }
        for (FileEntry entry : source) {
            if (filter == null || filter.accept(entry)) {
                result.add(entry);
            }
        }
        Collections.sort(result, (sort == null ? SortSpec.DEFAULT : sort).comparator());
        return result;
    }
}
