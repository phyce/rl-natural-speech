package dev.phyce.naturalspeech.ui.panels;

import dev.phyce.naturalspeech.enums.ElevenLabsModel;
import dev.phyce.naturalspeech.enums.SpeechEngine;
import dev.phyce.naturalspeech.enums.SpeechType;
import dev.phyce.naturalspeech.tts.ModelRepository;
import dev.phyce.naturalspeech.tts.TextToSpeech;
import dev.phyce.naturalspeech.tts.VoiceManager;
import dev.phyce.naturalspeech.tts.VoiceSource;
import dev.phyce.naturalspeech.tts.elevenlabs.ElevenLabsVoiceRepository;
import java.util.ArrayList;
import java.util.List;
import lombok.extern.slf4j.Slf4j;

/**
 * Picks the source a Speech Generation dropdown shows, moving a message type off a model that was switched off.
 */
@Slf4j
class SpeechSourceFallback {

	private final ModelRepository modelRepository;
	private final TextToSpeech textToSpeech;
	private final ElevenLabsVoiceRepository elevenLabsVoiceRepository;
	private final VoiceManager voiceManager;

	SpeechSourceFallback(ModelRepository modelRepository, TextToSpeech textToSpeech,
						 ElevenLabsVoiceRepository elevenLabsVoiceRepository, VoiceManager voiceManager) {
		this.modelRepository = modelRepository;
		this.textToSpeech = textToSpeech;
		this.elevenLabsVoiceRepository = elevenLabsVoiceRepository;
		this.voiceManager = voiceManager;
	}

	/**
	 * The saved source of a message type, unless its model was switched off: then the next offered model of the
	 * same engine (wrapping around), or "Piper - all" when there is none, and that choice is saved.
	 * The old engine-wide ElevenLabs entry, no longer offered, moves to the first enabled ElevenLabs model.
	 * Anything else that isn't offered (an ElevenLabs model without an API key, a Piper model whose files are missing)
	 * is kept as it is, so nothing is lost while it is temporarily unavailable.
	 */
	VoiceSource select(SpeechType speechType, List<VoiceSource> offered) {
		VoiceSource saved = voiceManager.getSource(speechType);
		if (offered.contains(saved)) return saved;

		VoiceSource selected = saved;
		if (saved.getModelName() == null) {
			VoiceSource first = nextOffered(saved, offered);
			if (first.getEngine() == SpeechEngine.ELEVENLABS) selected = first;
		}
		else if (isSwitchedOff(saved)) {
			selected = nextOffered(saved, offered);
		}

		if (!selected.equals(saved)) {
			log.debug("Speech source {} for {} is no longer offered, moving to {}", saved, speechType, selected);
			voiceManager.setSource(speechType, selected);
		}
		return selected;
	}

	private boolean isSwitchedOff(VoiceSource source) {
		String modelName = source.getModelName();
		if (source.getEngine() == SpeechEngine.PIPER) {
			return !textToSpeech.getModelConfig().isModelEnabled(modelName);
		}

		ElevenLabsModel model = ElevenLabsModel.fromId(modelName);
		return elevenLabsVoiceRepository.hasApiKey() && model != null &&
			!elevenLabsVoiceRepository.isModelEnabled(model);
	}

	// Stays on the saved engine, so a message type never moves onto ElevenLabs (and its credits) by itself.
	private VoiceSource nextOffered(VoiceSource saved, List<VoiceSource> offered) {
		List<String> modelNames = modelNames(saved.getEngine());
		int start = modelNames.indexOf(saved.getModelName());
		for (int step = 1; step <= modelNames.size(); step++) {
			VoiceSource candidate = VoiceSource.ofModel(modelNames.get(Math.floorMod(start + step, modelNames.size())));
			if (offered.contains(candidate)) return candidate;
		}
		return VoiceSource.PIPER;
	}

	// Every model of the engine in dropdown order, switched on or not.
	private List<String> modelNames(SpeechEngine engine) {
		List<String> modelNames = new ArrayList<>();
		if (engine == SpeechEngine.ELEVENLABS) {
			for (ElevenLabsModel model : ElevenLabsModel.values()) {
				modelNames.add(model.getId());
			}
		}
		else {
			for (ModelRepository.ModelURL modelURL : modelRepository.getModelURLS()) {
				modelNames.add(modelURL.getModelName());
			}
		}
		return modelNames;
	}
}
