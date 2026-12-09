package io.github.mimseo1.capstone;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;

@RestController
@RequestMapping("/api")
class PitcherController {

    private final PitcherQueries queries;

    PitcherController(PitcherQueries queries) {
        this.queries = queries;
    }

    @GetMapping("/seasons")
    List<Integer> seasons() {
        return queries.seasons();
    }

    @GetMapping("/seasons/{season}/rankings")
    PitcherQueries.RankingPage rankings(
            @PathVariable @Min(1982) @Max(9999) int season,
            @RequestParam(defaultValue = "") @Size(max = 100) String name,
            @RequestParam(defaultValue = "0") @Min(0) int page,
            @RequestParam(defaultValue = "50") @Min(1) @Max(100) int size) {
        return queries.rankings(season, name, page, size).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Season not found: " + season));
    }

    @GetMapping("/pitchers/{pitcherId}/seasons")
    PitcherQueries.PitcherHistory history(@PathVariable @Positive long pitcherId) {
        return queries.history(pitcherId).orElseThrow(() ->
                new ResponseStatusException(HttpStatus.NOT_FOUND, "Pitcher not found: " + pitcherId));
    }
}
