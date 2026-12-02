package com.museum.exhibit.domain;

import java.util.ArrayList;
import java.util.List;

/**
 * 一套册页藏品（如《花卉册》十二开）。册页本身是馆藏著录单位，
 * 但受光计量与限额下沉到每一个 {@link AlbumLeaf}。
 */
public class Album {

    private final String id;
    private final String name;
    private final String category;
    private final List<AlbumLeaf> leaves = new ArrayList<>();

    public Album(String id, String name, String category) {
        if (id == null || id.isBlank() || name == null || name.isBlank()) {
            throw new IllegalArgumentException("册页 id/name 不能为空");
        }
        this.id = id;
        this.name = name;
        this.category = category;
    }

    /** 按页码顺序追加一开。 */
    public AlbumLeaf addLeaf(String leafId, String leafName, int pageNo,
                             LightSensitivityGrade grade) {
        AlbumLeaf leaf = new AlbumLeaf(leafId, leafName == null || leafName.isBlank()
                ? name + " 第" + pageNo + "开" : leafName,
                id, name, pageNo, grade);
        leaves.add(leaf);
        return leaf;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public String category() {
        return category;
    }

    public List<AlbumLeaf> leaves() {
        return List.copyOf(leaves);
    }

    public AlbumLeaf leaf(String leafId) {
        return leaves.stream()
                .filter(l -> l.id().equals(leafId))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("册页 " + id + " 不存在页: " + leafId));
    }

    public int leafCount() {
        return leaves.size();
    }
}
