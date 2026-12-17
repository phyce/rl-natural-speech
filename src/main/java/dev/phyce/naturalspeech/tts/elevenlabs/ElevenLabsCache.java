package dev.phyce.naturalspeech.tts.elevenlabs;

import dev.phyce.naturalspeech.configs.NaturalSpeechConfig;
import dev.phyce.naturalspeech.tts.AudioCache;
import net.runelite.client.util.Filepath;

/**
 * The ElevenLabs audio cache, sized and switched by the ElevenLabs cache settings.
 */
public class ElevenLabsCache extends AudioCache {
	public ElevenLabsCache(Filepath directory, NaturalSpeechConfig config) {
		super(directory, config::elevenLabsCacheSize, config::elevenLabsCacheEnabled, "ElevenLabs");
	}
}
