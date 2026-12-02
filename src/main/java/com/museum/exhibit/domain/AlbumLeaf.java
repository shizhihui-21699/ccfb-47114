package com.museum.exhibit.domain;

/**
 * 册页中的一“开”（一页）。同一套册页轮流翻页展出时，各开分别计量受光量、
 * 分别适用年度上限与休养规则。
 */
public class AlbumLeaf extends LightItem {

    private final String albumId;
    private final int pageNo;
    private final String albumName;

    public AlbumLeaf(String id, String name, String albumId, String albumName,
                      int pageNo, LightSensitivityGrade grade) {
        super(id, name, grade);
        this.albumId = albumId;
        this.albumName = albumName;
        this.pageNo = pageNo;
        if (pageNo < 1) {
            throw new IllegalArgumentException("册页页码从 1 开始");
        }
    }

    public String albumId() {
        return albumId;
    }

    public int pageNo() {
        return pageNo;
    }

    public String albumName() {
        return albumName;
    }

    @Override
    public String displayName() {
        return albumName + "·第" + pageNo + "开（" + name() + "）";
    }

    @Override
    public String toString() {
        return "AlbumLeaf{" + id() + " of " + albumId + " p" + pageNo + ", " + status() + '}';
    }
}
