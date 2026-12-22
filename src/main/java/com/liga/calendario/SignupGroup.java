package com.liga.calendario;

import java.time.LocalDate;
import java.util.List;

/**
 * The people signed up for one event, in the order they came in.
 *
 * @param place the event's time and store. Null if not known; on a day with
 *              several events, that's whoever signed up before the form
 *              asked which one
 * @param onlyOfDay whether the day has no other event or group, so that the
 *              place needn't be spelled out
 */
public record SignupGroup(LocalDate date, String place, boolean onlyOfDay, List<EventSignup> signups) {

    public String placeLabel() {
        return place == null && !onlyOfDay ? "Sin tienda elegida" : place;
    }
}
