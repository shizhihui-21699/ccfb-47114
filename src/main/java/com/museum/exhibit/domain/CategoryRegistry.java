package com.museum.exhibit.domain;

/**
 * 按藏品类别/名称关键词推断光敏感分级。
 *
 * <p>无法识别时采用最保守的 {@link LightSensitivityGrade#PAPER_TEXTILE}，
 * 因为把光敏文物误判为不敏感的代价远大于反之。调用方也可以显式指定分级覆盖推断结果。</p>
 */
public final class CategoryRegistry {

    private CategoryRegistry() {
    }

    public static LightSensitivityGrade resolve(String categoryOrName, LightSensitivityGrade explicit) {
        if (explicit != null) {
            return explicit;
        }
        if (categoryOrName == null || categoryOrName.isBlank()) {
            return LightSensitivityGrade.PAPER_TEXTILE;
        }
        String c = categoryOrName.toLowerCase();

        // 先判“对光敏感”的油画/漆器等（“油画”里含“画”，必须先于纸本书画规则匹配）
        if (containsAny(c, "油画", "丙烯", "漆器", "漆", "皮革", "骨", "角", "竹木", "木雕",
                "oil", "painting", "lacquer", "leather")) {
            return LightSensitivityGrade.LIGHT_SENSITIVE;
        }
        // 纸本书画与织绣：对光特别敏感
        if (containsAny(c, "纸", "书画", "书法", "绘画", "画", "册页", "册", "页", "卷", "轴",
                "手稿", "文献", "文书", "档案", "水彩", "素描", "速写", "拓片", "拓本",
                "邮票", "照片", "相片", "底片", "皮毛", "毛皮", "织绣", "刺绣", "绣", "织",
                "丝", "绸", "绢", "缎", "锦", "绒", "棉", "麻", " textile", "paper",
                "calligraphy", "embroidery", "silk", "textile", "album")) {
            return LightSensitivityGrade.PAPER_TEXTILE;
        }
        // 对光不敏感的无机质地
        if (containsAny(c, "陶瓷", "瓷", "陶", "青铜", "铜", "金属", "金", "银", "铁", "玉",
                "石", "碑", "玻璃", "琉璃", "珐琅", "鼎", "炉", "佛像", "ceramic", "porcelain",
                "bronze", "metal", "jade", "stone", "glass")) {
            return LightSensitivityGrade.LIGHT_INSENSITIVE;
        }
        return LightSensitivityGrade.PAPER_TEXTILE;
    }

    private static boolean containsAny(String text, String... keywords) {
        for (String k : keywords) {
            if (text.contains(k.toLowerCase())) {
                return true;
            }
        }
        return false;
    }
}
