package com.lrtwjhs.lanjuan.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;

/**
 * 检索入口：先过滤条件，再匹配打分，最后按相关度或指定规则排序。
 *
 * Author: 一苇杭之 · Copyright @Lrtwjhs
 */
public final class SearchEngine {

    private SearchEngine() {
    }

    public static List<SearchHit> search(List<FileEntry> source, SearchQuery query,
                                         FileFilterSpec filter, SortSpec sort,
                                         boolean relevanceFirst, int limit) {
        List<SearchHit> hits = new ArrayList<>();
        if (source == null || source.isEmpty()) {
            return hits;
        }
        for (FileEntry entry : source) {
            if (filter != null && !filter.accept(entry)) {
                continue;
            }
            SearchHit hit = SearchMatcher.match(query, entry);
            if (hit != null) {
                hits.add(hit);
            }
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
