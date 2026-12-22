package com.liga.calendario;

import java.time.LocalDate;

/** An event in the sign-up form's list. */
public record EventOption(LocalDate value, String eventId, String label) {
}
