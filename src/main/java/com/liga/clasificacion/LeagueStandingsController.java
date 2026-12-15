package com.liga.clasificacion;

import com.liga.shared.Section;
import com.liga.shared.SectionAccess;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Optional;

/**
 * /clasificacion: the league's standings, drawn by this site from the LPI
 * MetaHub API (see {@link LeagueStandingsService}).
 */
@Controller
public class LeagueStandingsController {


    private final SectionAccess sectionAccess;
    private final LeagueStandingsService standingsService;
    private final String lpiSiteUrl;

    public LeagueStandingsController(SectionAccess sectionAccess, LeagueStandingsService standingsService,
                                     @Value("${liga.lpi.site-url:https://www.legapauperitalia.it}") String lpiSiteUrl) {
        this.sectionAccess = sectionAccess;
        this.standingsService = standingsService;
        this.lpiSiteUrl = lpiSiteUrl.endsWith("/") ? lpiSiteUrl.substring(0, lpiSiteUrl.length() - 1) : lpiSiteUrl;
    }

    /**
     * {@code temporada} picks one of the league's past seasons; without it,
     * the most recent season that has already started is shown.
     */
    @GetMapping("/clasificacion")
    public String standings(@RequestParam(value = "temporada", required = false) Long seasonId, Model model) {
        Section section = sectionAccess.requireEnabled("/clasificacion");

        List<LeagueStandingsService.SeasonOption> seasons = standingsService.seasons();
        if (seasonId != null && !seasons.isEmpty() && seasons.stream().noneMatch(s -> s.id() == seasonId)) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND);
        }

        model.addAttribute("section", section);
        model.addAttribute("seasons", seasons);
        Optional<LeagueStandings> standings = standingsService.standings(seasonId);
        standings.ifPresent(s -> model.addAttribute("standings", s));
        // The same season on the Lega Pauper Italia site, credited as the source.
        model.addAttribute("lpiUrl", standings
                .map(s -> lpiSiteUrl + "/seasons/" + s.season().id())
                .orElse(lpiSiteUrl));
        return "clasificacion";
    }
}
