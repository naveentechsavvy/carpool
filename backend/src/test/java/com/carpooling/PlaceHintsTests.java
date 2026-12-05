package com.carpooling;

import com.carpooling.integration.GeocodingClient;
import com.carpooling.integration.PlaceHints;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.json.JsonMapper;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Spelling correction and "main places" suggestions for place search (no network). */
class PlaceHintsTests {

    private final PlaceHints hints;

    PlaceHintsTests() throws Exception {
        hints = new PlaceHints(JsonMapper.builder().build());
    }

    private List<String> names(String q) {
        return hints.suggestions(hints.correct(q)).stream().map(GeocodingClient.Place::displayName).toList();
    }

    @Test
    void misspelledCitiesAreCorrected() {
        assertThat(hints.correct("banglore").city().city()).isEqualTo("Bengaluru");
        assertThat(hints.correct("bangalor").city().city()).isEqualTo("Bengaluru");
        assertThat(hints.correct("Bengalore").city().city()).isEqualTo("Bengaluru");
        assertThat(hints.correct("chenai").city().city()).isEqualTo("Chennai");
        assertThat(hints.correct("trichy").city().city()).isEqualTo("Tiruchirappalli");
        assertThat(hints.correct("vaniambadi").city().city()).isEqualTo("Vaniyambadi");
        assertThat(hints.correct("banglore electronic").query()).isEqualTo("electronic Bengaluru");
        // Ordinary words are left alone.
        assertThat(hints.correct("main road").city()).isNull();
    }

    @Test
    void cityAloneSuggestsItsMainPlaces() {
        List<String> n = names("banglore");
        assertThat(n.get(0)).startsWith("Bengaluru, Karnataka");
        assertThat(n).anyMatch(s -> s.startsWith("Majestic"))
                .anyMatch(s -> s.startsWith("Kempegowda International Airport"))
                .anyMatch(s -> s.startsWith("Electronic City"));
    }

    @Test
    void extraWordsNarrowTheSuggestions() {
        assertThat(names("banglore electronic")).containsExactly("Electronic City, Bengaluru, Karnataka, India");
        assertThat(names("bangalore airport")).singleElement().asString().startsWith("Kempegowda International Airport");
        // A well-known place typed alone, even with a typo.
        assertThat(names("majestc")).singleElement().asString().startsWith("Majestic");
        assertThat(names("koyambedu")).singleElement().asString().contains("Chennai");
    }

    @Test
    void placeNamesBecomeSearchPatterns() {
        String v = hints.nameRegex("Vaniyambadi Bus Station, Krishnagiri - Ranipet Road, Vaniyambadi, Tamil Nadu");
        // Known spellings of the town are included too.
        assertThat(v).isEqualTo("\\m(vaniyambadi|vaniambadi|vaniyampadi)\\M");
        // Station words are dropped and both spellings of the city are covered.
        String b = hints.nameRegex("KSR Bengaluru City Railway Station, Bengaluru, Karnataka");
        assertThat(b).contains("ksr\\s+bengaluru").contains("bangalore").contains("bengaluru").doesNotContain("station");
        assertThat(hints.nameRegex("12, Bus Stand")).isEmpty();
    }

    @Test
    void busStopBusStandAndBusStationMeanTheSamePlace() {
        assertThat(names("vaniyambadi bus stop")).contains("Vaniyambadi Bus Station, Vaniyambadi, Tamil Nadu, India");
        assertThat(names("vaniyambadi busstand")).anyMatch(s -> s.startsWith("Vaniyambadi Bus Station"));
        assertThat(names("vellore bus stand")).anyMatch(s -> s.startsWith("Vellore Old Bus Stand"));
        assertThat(PlaceHints.mentionsBusStop("vaniyambadi bus stop")).isTrue();
        assertThat(PlaceHints.mentionsBusStop("vaniyambadi hotel")).isFalse();
        assertThat(PlaceHints.asBusStation("Vaniyambadi busstand")).isEqualTo("Vaniyambadi bus station");
    }

    @Test
    void distancesKeepResultsInTheNamedTown() {
        // Vaniyambadi to Vellore is about 70 km; Vaniyambadi to Vaniyambalam (Kerala) is over 250 km.
        assertThat(GeocodingClient.kmBetween(12.6826, 78.6201, 12.9165, 79.1325)).isBetween(55.0, 75.0);
        assertThat(GeocodingClient.kmBetween(12.6826, 78.6201, 11.18, 76.30)).isGreaterThan(250.0);
    }
}
