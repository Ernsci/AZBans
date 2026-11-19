package me.eren.advancedbans.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandFlagsTest {

    @Test
    void plainReasonPassesThrough() {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags("spamming the chat");
        assertFalse(flags.ip());
        assertFalse(flags.silent());
        assertFalse(flags.server());
        assertEquals("spamming the chat", flags.reason());
    }

    @Test
    void flagsAreStrippedInAnyOrder() {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags("-server -s -ip griefing the spawn");
        assertTrue(flags.server());
        assertTrue(flags.silent());
        assertTrue(flags.ip());
        assertEquals("griefing the spawn", flags.reason());
    }

    @Test
    void flagsAreStrippedWhenSpaceDelimitedOrAlone() {
        assertTrue(CommandFlags.parseLeadingFlags("-server").server());
        assertTrue(CommandFlags.parseLeadingFlags("-server   ").server());
        assertEquals("", CommandFlags.parseLeadingFlags("-server").reason());
        assertEquals("cheating", CommandFlags.parseLeadingFlags("-server cheating").reason());
    }

    @Test
    void scopeOfMapsFlagsToScopeString() {
        assertEquals("network", CommandFlags.scopeOf(CommandFlags.parseLeadingFlags("spam")));
        assertEquals("server", CommandFlags.scopeOf(CommandFlags.parseLeadingFlags("-server spam")));
    }

    @Test
    void flagsAreNotStrippedMidString() {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags("griefing -server the spawn");
        assertFalse(flags.server());
        assertEquals("griefing -server the spawn", flags.reason());
    }

    @Test
    void unknownFlagsAreNotStripped() {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags("-x spam");
        assertFalse(flags.silent());
        assertEquals("-x spam", flags.reason());
    }

    @Test
    void nullInputIsSafe() {
        CommandFlags.Flags flags = CommandFlags.parseLeadingFlags(null);
        assertFalse(flags.server());
        assertEquals("", flags.reason());
    }
}
