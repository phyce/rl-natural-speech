package dev.phyce.naturalspeech.tts;

import static dev.phyce.naturalspeech.configs.NaturalSpeechConfig.CONFIG_GROUP;
import dev.phyce.naturalspeech.configs.NaturalSpeechConfig.ConfigKeys;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import javax.annotation.CheckForNull;
import lombok.NonNull;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.config.ConfigManager;

/**
 * Voice IDs from the "Excluded random voices" setting. They are skipped whenever a voice is picked at random,
 * voices set explicitly for a character are not affected.
 */
@Slf4j
public class ExcludedVoices {
	private final ConfigManager configManager;

	private String parsedText = "";
	private Set<VoiceID> excludedVoiceIDs = Set.of();

	public ExcludedVoices(ConfigManager configManager) {
		this.configManager = configManager;
	}

	/**
	 * Picks the voice for a character by the hash of its name, same as without exclusions.
	 * Only when that voice is excluded, a voice is picked from the rest of the pool,
	 * so excluding a voice does not change the voice of every other character.
	 */
	@CheckForNull
	public VoiceID pick(@NonNull List<VoiceID> pool, int hashCode) {
		if (pool.isEmpty()) return null;

		VoiceID voiceID = pool.get(Math.abs(hashCode) % pool.size());
		Set<VoiceID> excluded = get();
		if (!excluded.contains(voiceID)) return voiceID;

		List<VoiceID> allowed = allowed(pool, excluded);
		if (allowed.isEmpty()) return null;
		return allowed.get(Math.floorMod(hashCode, allowed.size()));
	}

	@CheckForNull
	public VoiceID pickRandom(@NonNull List<VoiceID> pool) {
		List<VoiceID> allowed = allowed(pool, get());
		if (allowed.isEmpty()) return null;
		return allowed.get((int) (Math.random() * allowed.size()));
	}

	private static List<VoiceID> allowed(List<VoiceID> pool, Set<VoiceID> excluded) {
		if (excluded.isEmpty()) return pool;
		return pool.stream().filter(voiceID -> !excluded.contains(voiceID)).collect(Collectors.toList());
	}

	private synchronized Set<VoiceID> get() {
		String text = configManager.getConfiguration(CONFIG_GROUP, ConfigKeys.EXCLUDED_VOICES);
		if (text == null) text = "";

		if (!text.equals(parsedText)) {
			excludedVoiceIDs = parse(text);
			parsedText = text;
			log.debug("Excluding {} voices from random voice assignment", excludedVoiceIDs.size());
		}
		return excludedVoiceIDs;
	}

	private static Set<VoiceID> parse(String text) {
		Set<VoiceID> voiceIDs = new HashSet<>();
		for (String token : text.split("[,\\s]+")) {
			if (token.isEmpty()) continue;

			VoiceID voiceID = VoiceID.fromIDString(token);
			if (voiceID == null) {
				log.debug("Ignoring invalid excluded voice ID: {}", token);
				continue;
			}
			voiceIDs.add(voiceID);
		}
		return Set.copyOf(voiceIDs);
	}
}
