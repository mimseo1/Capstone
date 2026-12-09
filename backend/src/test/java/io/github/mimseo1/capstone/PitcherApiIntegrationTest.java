package io.github.mimseo1.capstone;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.testcontainers.containers.PostgreSQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.nio.file.Path;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class PitcherApiIntegrationTest {

    @Container
    static final PostgreSQLContainer<?> postgres = new PostgreSQLContainer<>("postgres:16-alpine");

    @DynamicPropertySource
    static void configureDataSource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", postgres::getJdbcUrl);
        registry.add("spring.datasource.username", postgres::getUsername);
        registry.add("spring.datasource.password", postgres::getPassword);
    }

    @Autowired
    PitcherSeasonSource source;

    @Autowired
    PitcherSeasonImporter importer;

    @Autowired
    PitcherQueries queries;

    @Autowired
    MockMvc mvc;

    @Test
    void reimportingARealSeasonPreservesEveryRankingAndPitcherId() throws Exception {
        var entries = source.read(Path.of(".."), 1998);
        importer.importRecords(entries);
        var before = queries.rankings(1998, "가내영", 0, 10).orElseThrow();
        assertThat(before.items()).hasSize(1);
        long id = before.items().getFirst().pitcherId();
        assertThat(before.items().getFirst().record().teams()).containsExactlyInAnyOrder("쌍방울", "현대");

        importer.importRecords(entries);
        assertThat(queries.rankings(1998, "가내영", 0, 10)).contains(before);

        var firstPage = queries.rankings(1998, "", 0, 100).orElseThrow();
        var secondPage = queries.rankings(1998, "", 1, 100).orElseThrow();
        assertThat(firstPage.hasNext()).isTrue();
        assertThat(secondPage.hasNext()).isFalse();
        var all = java.util.stream.Stream.concat(firstPage.items().stream(), secondPage.items().stream()).toList();
        assertThat(all).hasSize(entries.size())
                .extracting(PitcherQueries.RankedPitcher::pitcherId).doesNotHaveDuplicates();

        mvc.perform(get("/api/pitchers/{pitcherId}/seasons", id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("가내영"))
                .andExpect(jsonPath("$.seasons[0].season").value(1998));
    }

    @Test
    void breaksTiesByIdAcrossPagesAndKeepsSourceNameDisambiguation() throws Exception {
        importer.importRecords(List.of(entry("테스트김민수B", 2026, 120, "LG"),
                entry("테스트김민수", 2026, 120, "한화"), entry("테스트정현우", 2026, 119, "키움"),
                entry("테스트김민수", 2025, 110, "한화")));
        var first = queries.rankings(2026, "", 0, 1).orElseThrow();
        var second = queries.rankings(2026, "", 1, 1).orElseThrow();
        var firstPitcher = first.items().getFirst();
        var secondPitcher = second.items().getFirst();
        assertThat(firstPitcher.pitcherId()).isLessThan(secondPitcher.pitcherId());
        assertThat(firstPitcher.record().stats().pai()).isEqualTo(secondPitcher.record().stats().pai());

        mvc.perform(get("/api/seasons/2026/rankings").param("name", "테스트김민수").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("테스트김민수"))
                .andExpect(jsonPath("$.hasNext").value(true));
        mvc.perform(get("/api/seasons/2026/rankings")
                        .param("name", "테스트김민수").param("page", "1").param("size", "1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].name").value("테스트김민수B"))
                .andExpect(jsonPath("$.hasNext").value(false));
        mvc.perform(get("/api/pitchers/{pitcherId}/seasons", firstPitcher.pitcherId()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.seasons[0].season").value(2026))
                .andExpect(jsonPath("$.seasons[1].season").value(2025));
    }

    @Test
    void rejectsInvalidRequestsAndReportsMissingResources() throws Exception {
        mvc.perform(get("/api/pitchers/{pitcherId}/seasons", Long.MAX_VALUE))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.detail").value("Pitcher not found: " + Long.MAX_VALUE));
        mvc.perform(get("/api/pitchers/0/seasons")).andExpect(status().isBadRequest());
        mvc.perform(get("/api/seasons/9999/rankings")).andExpect(status().isNotFound());
        mvc.perform(get("/api/seasons/1998/rankings").param("size", "101"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/seasons/1998/rankings").param("page", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void rollsBackTheEntireImportWhenOneRowFails() {
        var valid = entry("테스트강민수", 2027, 111, "LG");
        var invalid = entry("테스트차민수", 2027, 110);
        assertThatThrownBy(() -> importer.importRecords(List.of(valid, invalid)))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThat(queries.seasons()).doesNotContain(2027);
    }

    private PitcherSeasonSource.Entry entry(String name, int year, double pai, String... teams) {
        return new PitcherSeasonSource.Entry(
                new PitcherSeasonSource.Key(name, year), List.of(teams),
                new SeasonStats(pai, pai - 2, 100, 99, 8, 3, 1));
    }
}
