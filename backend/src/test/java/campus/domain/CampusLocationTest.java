package campus.domain;

import campus.exception.ApiException;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;

class CampusLocationTest {
    private final List<String> buildings = List.of("闵行·剑川路6号楼","普陀·同普路6号楼","闵行·虹梅南路6号楼",
            "闵行·剑川路16号楼","闵行·剑川路10号楼","普陀·中北18舍","普陀·物理楼","闵行·物理楼",
            "闵行·图书馆","普陀·图书馆","普陀·老图书馆","闵行·第三教学楼");

    @Test
    void disambiguatesBeforeFillingDraft() {
        assertThat(CampusLocation.find("闵行虹梅南路研究生公寓6号楼305室漏水",buildings))
                .isEqualTo(new CampusLocation.Match("闵行·虹梅南路6号楼","305室漏水"));
        assertThat(CampusLocation.resolve("闵行研究生公寓6号楼",buildings)).isEqualTo("闵行·虹梅南路6号楼");
        assertThat(CampusLocation.resolve("普陀6号楼",buildings)).isEqualTo("普陀·同普路6号楼");
        assertThat(CampusLocation.resolve("16号楼",buildings)).isEqualTo("闵行·剑川路16号楼");
        assertThat(CampusLocation.resolve("中北18舍",buildings)).isEqualTo("普陀·中北18舍");
        assertThat(CampusLocation.resolve("中北物理楼",buildings)).isEqualTo("普陀·物理楼");
        assertThat(CampusLocation.resolve("格致楼",buildings)).isEqualTo("普陀·物理楼");
        assertThat(CampusLocation.resolve("三教",buildings)).isEqualTo("闵行·第三教学楼");
        assertThat(CampusLocation.resolve("老图书馆",buildings)).isEqualTo("普陀·老图书馆");
    }

    @Test
    void rejectsAmbiguousOrMissingLocations() {
        assertThatThrownBy(() -> CampusLocation.find("闵行6号楼305",buildings))
                .isInstanceOf(ApiException.class).hasMessageContaining("剑川路").hasMessageContaining("虹梅南路");
        assertThatThrownBy(() -> CampusLocation.find("图书馆",buildings)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> CampusLocation.find("闵行老图书馆",buildings)).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> CampusLocation.find("虹梅南路10号楼",buildings)).isInstanceOf(ApiException.class);
    }
}
