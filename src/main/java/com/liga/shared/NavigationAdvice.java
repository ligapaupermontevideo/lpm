package com.liga.shared;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ModelAttribute;

import java.util.List;

/**
 * Feeds the site-wide navigation bar (see {@code fragments/layout.html}) on
 * every page: which sections to link (the same enabled ones the home page
 * shows) and the current path, so the bar can highlight where the visitor
 * is. Thymeleaf 3.1 no longer exposes the request to templates, hence the
 * path is passed in explicitly.
 */
@ControllerAdvice
public class NavigationAdvice {

    private final SectionAccess sectionAccess;

    public NavigationAdvice(SectionAccess sectionAccess) {
        this.sectionAccess = sectionAccess;
    }

    @ModelAttribute("navSections")
    public List<Section> navSections() {
        return sectionAccess.enabledSections();
    }

    @ModelAttribute("currentPath")
    public String currentPath(HttpServletRequest request) {
        return request.getRequestURI();
    }
}
