package com.liga.mazos;

import java.util.List;

/**
 * A deck available to reserve, sourced live from the league's Moxfield
 * profile (see {@link MoxfieldDeckService}) rather than stored locally —
 * the league keeps its decklists up to date there, not in this codebase.
 * <p>
 * {@code colors} is the deck's mana colors in WUBRG order (e.g.
 * {@code ["U", "B"]} for a Dimir deck), used to show mana symbols next to
 * its name — see {@link DeckCatalog} for where this is sourced from.
 * <p>
 * {@code mainCardId} is Moxfield's id for the deck's featured card (its
 * {@code mainCardId} field), used to show that card's art. May be null:
 * the bundled {@link DeckCatalog} snapshot doesn't carry it, and neither
 * do decks persisted before this field existed. When the featured card is
 * one face of a double-faced card, Moxfield sets {@code mainCardIdIsCardFace}
 * and the id is that face's, not a card's — kept here as
 * {@code mainCardIsFace}, since the two kinds of id live under different
 * image URLs and can collide (the same id names an unrelated card).
 */
public record Deck(String id, String name, String format, String url, List<String> colors,
                   String mainCardId, boolean mainCardIsFace) {

    public Deck(String id, String name, String format, String url, List<String> colors) {
        this(id, name, format, url, colors, null, false);
    }

    /** Moxfield's cropped art of the deck's featured card, or null if unknown. */
    public String artUrl() {
        if (mainCardId == null || mainCardId.isBlank()) {
            return null;
        }
        String kind = mainCardIsFace ? "card-face-" : "card-";
        return "https://assets.moxfield.net/cards/" + kind + mainCardId + "-art_crop.webp";
    }
}
