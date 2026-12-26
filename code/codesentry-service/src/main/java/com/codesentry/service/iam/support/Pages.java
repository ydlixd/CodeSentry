package com.codesentry.service.iam.support;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.codesentry.common.api.PageQuery;
import com.codesentry.common.api.PageResult;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

/**
 * 分页工具：统一把 PageQuery 转换为 MyBatis-Plus 的 Page，并把实体页转换为视图页。
 * <p>页码与页大小由 PageQuery 自身兜底（page 最小 1、size 最小 20、上限 200）。</p>
 */
public final class Pages {

    private Pages() {
    }

    /**
     * 按查询条件构造 MyBatis-Plus 分页对象。
     */
    public static <T> Page<T> of(PageQuery query) {
        PageQuery q = query == null ? new PageQuery() : query;
        return new Page<>(q.getPage(), q.getSize());
    }

    /**
     * 直接把实体页转换为视图页。
     */
    public static <E> PageResult<E> toResult(Page<E> page) {
        return PageResult.of(page.getTotal(), (int) page.getCurrent(), (int) page.getSize(), page.getRecords());
    }

    /**
     * 把实体页逐条映射为视图页。
     */
    public static <E, V> PageResult<V> toResult(Page<E> page, Function<E, V> mapper) {
        List<V> items = new ArrayList<>(page.getRecords().size());
        for (E record : page.getRecords()) {
            items.add(mapper.apply(record));
        }
        return PageResult.of(page.getTotal(), (int) page.getCurrent(), (int) page.getSize(), items);
    }

    /**
     * 构造空分页结果，用于数据范围过滤后确知无数据的场景。
     */
    public static <V> PageResult<V> empty(PageQuery query) {
        PageQuery q = query == null ? new PageQuery() : query;
        return PageResult.empty(q.getPage(), q.getSize());
    }
}
