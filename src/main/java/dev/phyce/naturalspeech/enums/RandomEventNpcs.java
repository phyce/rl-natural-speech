package dev.phyce.naturalspeech.enums;

import java.util.Set;
import net.runelite.api.gameval.NpcID;

public final class RandomEventNpcs {

	// The NPCs that appear next to you and call out until you deal with them.
	// Same list as RuneLite's Random Events plugin (RandomEventPlugin.EVENT_NPCS).
	private static final Set<Integer> APPROACHING = Set.of(
		NpcID.MACRO_BEEKEEPER_INVITATION, // Bee keeper
		NpcID.MACRO_COMBILOCK_PIRATE, // Capt' Arnav
		NpcID.MACRO_COUNTCHECK_SURFACE, // Count Check
		NpcID.MACRO_COUNTCHECK_UNDERWATER,
		NpcID.MACRO_DRILLDEMON_INVITATION, // Sergeant Damien
		NpcID.MACRO_DWARF, // Drunken Dwarf
		NpcID.MACRO_EVIL_BOB_OUTSIDE, // Evil Bob
		NpcID.MACRO_EVIL_BOB_PRISON,
		NpcID.MACRO_FORESTER_INVITATION, // Freaky Forester
		NpcID.MACRO_FROG_CRIER, // Frog
		NpcID.MACRO_GENI, // Genie
		NpcID.MACRO_GENI_UNDERWATER,
		NpcID.MACRO_GILES, // Giles
		NpcID.MACRO_GILES_UNDERWATER,
		NpcID.MACRO_GRAVEDIGGER_INVITATION, // Leo
		NpcID.MACRO_HIGHWAYMAN, // Rick Turpentine
		NpcID.MACRO_HIGHWAYMAN_UNDERWATER,
		NpcID.MACRO_JEKYLL, // Dr Jekyll
		NpcID.MACRO_JEKYLL_UNDERWATER,
		NpcID.MACRO_MAGNESON_INVITATION, // Quiz Master
		NpcID.MACRO_MAZE_INVITATION, // Mysterious Old Man
		NpcID.MACRO_MILES, // Miles
		NpcID.MACRO_MILES_UNDERWATER,
		NpcID.MACRO_MIME_INVITATION, // Mysterious Old Man
		NpcID.MACRO_MYSTERIOUS_OLD_MAN,
		NpcID.MACRO_MYSTERIOUS_OLD_MAN_UNDERWATER,
		NpcID.MACRO_NILES, // Niles
		NpcID.MACRO_NILES_UNDERWATER,
		NpcID.MACRO_PILLORY_GUARD, // Pillory guard
		NpcID.MACRO_SANDWICH_LADY_NPC, // Sandwich lady
		NpcID.GRAB_POSTMAN, // Postie Pete
		NpcID.PATTERN_INVITATION, // Dunce
		NpcID.PINBALL_INVITATION // Flippa
	);

	// The NPCs you meet inside the events.
	private static final Set<Integer> IN_EVENT = Set.of(
		NpcID.MACRO_BEEKEEPER, // Bee keeper
		NpcID.MACRO_CUBENPC, // Mysterious Old Man
		NpcID.MACRO_DRILLDEMON, // Sergeant Damien
		NpcID.MACRO_EVIL_BOB_ISLAND, // Evil Bob
		NpcID.MACRO_EVIL_BOB_FEMALE_SERVANT, // Servant
		NpcID.MACRO_FORESTER_M, // Freaky Forester
		NpcID.MACRO_FROG_PRIN_A, // Frog prince/princess
		NpcID.MACRO_FROG_PRIN_B,
		NpcID.MACRO_FROG_PRIN_HE,
		NpcID.MACRO_FROG_PRIN_SHE,
		NpcID.MACRO_GRAVEDIGGER, // Leo
		NpcID.MACRO_MAGNESON, // Quiz Master
		NpcID.MACRO_TRIFFIDSEED, // Strange plant
		NpcID.PRISONPETE_PETE // Prison Pete
	);

	private RandomEventNpcs() {}

	public static boolean isRandomEventNpc(int npcId) {
		return APPROACHING.contains(npcId) || IN_EVENT.contains(npcId);
	}
}
