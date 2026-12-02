package com.museum.exhibit.domain;

/**
 * 单件馆藏文物（如纸本立轴、织绣袍服、青铜器）。
 */
public class Artifact extends LightItem {

    /** 藏品类别/名称描述，用于推断光照分级。 */
    private final String category;
    /** 藏品号（可空）。 */
    private final String collectionNo;

    public Artifact(String id, String name, String category, LightSensitivityGrade grade) {
        this(id, name, category, null, grade);
    }

    public Artifact(String id, String name, String category, String collectionNo,
                    LightSensitivityGrade grade) {
        super(id, name, grade);
        this.category = category;
        this.collectionNo = collectionNo;
    }

    public String category() {
        return category;
    }

    public String collectionNo() {
        return collectionNo;
    }

    @Override
    public String displayName() {
        return name();
    }

    @Override
    public String toString() {
        return "Artifact{" + id() + ", " + name() + ", " + grade() + ", " + status() + '}';
    }
}
