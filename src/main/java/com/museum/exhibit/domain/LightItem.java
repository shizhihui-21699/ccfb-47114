package com.museum.exhibit.domain;

/**
 * 受光计量对象：单件文物 {@link Artifact} 或册页中的一 {@link AlbumLeaf}。
 *
 * <p>册页整套是一个藏品（{@link Album}），但轮流翻页展出时每一开页各自是独立的
 * 计量与限额主体，因此曝光台账、预警与休养状态都挂在本接口的实现上。</p>
 */
public abstract class LightItem {

    private final String id;
    private final String name;
    private final LightSensitivityGrade grade;
    private ArtifactStatus status = ArtifactStatus.IN_STORAGE;

    protected LightItem(String id, String name, LightSensitivityGrade grade) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("计量对象 id 不能为空");
        }
        if (name == null || name.isBlank()) {
            throw new IllegalArgumentException("计量对象 name 不能为空");
        }
        if (grade == null) {
            throw new IllegalArgumentException("光照敏感分级不能为空");
        }
        this.id = id;
        this.name = name;
        this.grade = grade;
    }

    public String id() {
        return id;
    }

    public String name() {
        return name;
    }

    public LightSensitivityGrade grade() {
        return grade;
    }

    public ArtifactStatus status() {
        return status;
    }

    public void status(ArtifactStatus newStatus) {
        if (newStatus == null) {
            throw new IllegalArgumentException("状态不能为空");
        }
        this.status = newStatus;
    }

    /** 供报表/日志使用的稳定显示名，如 “《花卉册》第二开”。 */
    public abstract String displayName();
}
