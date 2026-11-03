package com.gathin.tvhome;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class NameRollerTest {
    @Test public void greetingFollowsTheDay() {
        assertEquals(R.string.fork_greet_night_owl, NameRoller.greetingFor(0));
        assertEquals(R.string.fork_greet_night_owl, NameRoller.greetingFor(4));
        assertEquals(R.string.good_morning, NameRoller.greetingFor(5));
        assertEquals(R.string.good_morning, NameRoller.greetingFor(11));
        assertEquals(R.string.fork_greet_noon, NameRoller.greetingFor(12));
        assertEquals(R.string.good_afternoon, NameRoller.greetingFor(13));
        assertEquals(R.string.good_afternoon, NameRoller.greetingFor(16));
        assertEquals(R.string.good_evening, NameRoller.greetingFor(17));
        assertEquals(R.string.good_evening, NameRoller.greetingFor(20));
        assertEquals(R.string.good_night, NameRoller.greetingFor(21));
        assertEquals(R.string.good_night, NameRoller.greetingFor(23));
    }
}
