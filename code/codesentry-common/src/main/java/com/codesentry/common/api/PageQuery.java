package com.codesentry.common.api;

/** 分页请求参数。page 从 1 开始，size 上限 200。 */
public class PageQuery {

    private int page = 1;
    private int size = 20;
    private String keyword;

    public int getPage() {
        return page < 1 ? 1 : page;
    }

    public void setPage(int page) {
        this.page = page;
    }

    public int getSize() {
        if (size < 1) {
            return 20;
        }
        return Math.min(size, 200);
    }

    public void setSize(int size) {
        this.size = size;
    }

    public String getKeyword() {
        return keyword;
    }

    public void setKeyword(String keyword) {
        this.keyword = keyword;
    }
}
