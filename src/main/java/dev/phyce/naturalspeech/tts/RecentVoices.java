package dev.phyce.naturalspeech.tts;

import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import lombok.NonNull;
import lombok.Value;

/**
 * Voices assigned or heard during this session, newest first, for the right-click "Recent voices" option.
 * Assigned and heard voices are kept apart, so voices heard in a crowd don't push out the ones you assigned.
 */
public class RecentVoices {
	private static final int MAX_ASSIGNED = 5;
	private static final int MAX_HEARD = 5;

	private final Deque<Entry> assigned = new LinkedList<>();
	private final Deque<Entry> heard = new LinkedList<>();

	public synchronized void assigned(@NonNull VoiceID voiceID, @NonNull String characterName) {
		add(assigned, new Entry(voiceID, characterName, true), MAX_ASSIGNED);
	}

	public synchronized void heard(@NonNull VoiceID voiceID, @NonNull String characterName) {
		add(heard, new Entry(voiceID, characterName, false), MAX_HEARD);
	}

	/**
	 * @return assigned voices first, then heard voices, newest first, each voice once.
	 */
	public synchronized List<Entry> list() {
		Map<VoiceID, Entry> entries = new LinkedHashMap<>();
		for (Entry entry : assigned) entries.putIfAbsent(entry.getVoiceID(), entry);
		for (Entry entry : heard) entries.putIfAbsent(entry.getVoiceID(), entry);
		return new ArrayList<>(entries.values());
	}

	private static void add(Deque<Entry> entries, Entry entry, int max) {
		entries.removeIf(existing -> existing.getVoiceID().equals(entry.getVoiceID()));
		entries.addFirst(entry);
		while (entries.size() > max) entries.removeLast();
	}

	@Value
	public static class Entry {
		VoiceID voiceID;
		String characterName;
		boolean assigned;
	}
}
