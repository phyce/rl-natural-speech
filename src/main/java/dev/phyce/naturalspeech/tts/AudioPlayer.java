package dev.phyce.naturalspeech.tts;

import dev.phyce.naturalspeech.helpers.PluginHelper;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.util.concurrent.ConcurrentHashMap;
import javax.sound.sampled.AudioFormat;
import javax.sound.sampled.AudioInputStream;
import javax.sound.sampled.AudioSystem;
import javax.sound.sampled.DataLine;
import javax.sound.sampled.FloatControl;
import javax.sound.sampled.LineUnavailableException;
import javax.sound.sampled.SourceDataLine;
import lombok.extern.slf4j.Slf4j;
import net.runelite.client.plugins.Plugin;

@Slf4j
public class AudioPlayer {
	private static final long VOLUME_CHECK_MILLIS = 20;
	private static final long PLAYBACK_GRACE_MILLIS = 1000;

	private final AudioFormat format;
	private final PlaybackGate playbackGate;
	private final ConcurrentHashMap<String, SourceDataLine> activeLines = new ConcurrentHashMap<>();

	public AudioPlayer(PlaybackGate playbackGate) {
		this.playbackGate = playbackGate;
		format = new AudioFormat(AudioFormat.Encoding.PCM_SIGNED,
			22050.0F, // Sample Rate
			16, // Sample Size in Bits
			1, // Channels
			2, // Frame Size
			22050.0F, // Frame Rate
			false); // Little Endian
	}

	public static void setVolume(SourceDataLine line, float volume) {

		if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
			FloatControl volumeControl = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
			volumeControl.setValue(Math.max(volumeControl.getMinimum(), Math.min(volumeControl.getMaximum(), volume)));
		}
	}

//	public static void setVolume(SourceDataLine line, float masterVolumePercent) {
//		if (line.isControlSupported(FloatControl.Type.MASTER_GAIN)) {
//			FloatControl volumeControl = (FloatControl) line.getControl(FloatControl.Type.MASTER_GAIN);
//
//			float max = volumeControl.getMaximum();
//			float min = volumeControl.getMinimum(); // Often a negative value.
//
//			// Convert the volume from 0-100 scale to the min-max dB scale.
//			float volume = min + masterVolumePercent * (max - min) / 100.0f;
//
//			volumeControl.setValue(volume);
//		}
//	}

	public void stop() {
		activeLines.forEach((name, line) -> {
			try {
				line.stop();
				line.flush();
				line.close();
			} catch (Exception ignored) {}
		});
		activeLines.clear();
	}

	public void stopQueue(String queueName) {
		SourceDataLine line = activeLines.remove(queueName);
		if (line == null) return;
		try {
			// close() unblocks the line.write/line.drain happening on the
			// audio thread; stop() before close just delays that unblock.
			line.close();
		} catch (Exception e) {
			log.debug("stopQueue: error while interrupting line for {}", queueName, e);
		}
	}

	public void playClip(byte[] audioData, float volume) {
		playClip(audioData, volume, null, false);
	}

	public void playClip(byte[] audioData, float volume, String queueName, boolean narration) {
		if (narration) playbackGate.narrationStarted();
		try {
			play(audioData, volume, queueName, narration);
		} finally {
			if (narration) playbackGate.narrationFinished(queueName);
		}
	}

	private float applyVolume(SourceDataLine line, float volume, boolean narration, float appliedVolume) {
		float targetVolume = narration ? volume : playbackGate.otherVoiceVolume(volume);
		if (targetVolume != appliedVolume) setVolume(line, targetVolume);
		return targetVolume;
	}

	private void waitUntilPlayed(SourceDataLine line, long totalFrames, float volume, boolean narration, float appliedVolume) {
		long deadline = System.currentTimeMillis() + totalFrames * 1000 / (long) format.getFrameRate() + PLAYBACK_GRACE_MILLIS;
		while (line.isOpen() && line.getLongFramePosition() < totalFrames && System.currentTimeMillis() < deadline) {
			appliedVolume = applyVolume(line, volume, narration, appliedVolume);
			try {
				Thread.sleep(VOLUME_CHECK_MILLIS);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
				return;
			}
		}
	}

	private void play(byte[] audioData, float volume, String queueName, boolean narration) {
		AudioInputStream audioInputStream = null;
		SourceDataLine line = null;

		try {
			audioInputStream = new AudioInputStream(
				new ByteArrayInputStream(audioData),
				this.format,
				audioData.length / this.format.getFrameSize());

			DataLine.Info info = new DataLine.Info(SourceDataLine.class, this.format);
			line = (SourceDataLine) AudioSystem.getLine(info);

			line.open(this.format);
			line.start();

			if (queueName != null) {
				SourceDataLine previous = activeLines.put(queueName, line);
				if (previous != null) {
					try { previous.close(); } catch (Exception ignored) {}
				}
			}

			float appliedVolume = applyVolume(line, volume, narration, Float.NaN);

			byte[] buffer = new byte[1024];
			int bytesRead;

			while ((bytesRead = audioInputStream.read(buffer)) != -1) {
				if (!line.isOpen()) break;
				appliedVolume = applyVolume(line, volume, narration, appliedVolume);
				try {
					line.write(buffer, 0, bytesRead);
				} catch (IllegalArgumentException | IllegalStateException e) {
					// line closed externally via stopQueue
					break;
				}
			}
			waitUntilPlayed(line, audioData.length / format.getFrameSize(), volume, narration, appliedVolume);
			try {
				if (line.isOpen()) line.drain();
			} catch (IllegalStateException e) {
				// line closed mid-drain
			}
		} catch (IOException | LineUnavailableException e) {
			log.error("Clip failed to play", e);
		} finally {
			if (queueName != null && line != null) {
				activeLines.remove(queueName, line);
			}
			if (line != null) line.close();
			if (audioInputStream != null) {
				try {
					audioInputStream.close();
				} catch (IOException e) {
					log.error("Line failed to close", e);
				}
			}
		}
	}

	//	public static int calculateAudioLength(byte[] audioClip) {
	//		final int bytesPerSample = 2; // 16-bit mono
	//		final int sampleRate = 22050; // Hz
	//
	//		int totalSamples = audioClip.length / bytesPerSample;
	//
	//		return (int) ((totalSamples / (double) sampleRate) * 1000);
	//	}


	//	public AudioInputStream applyEffectsToStream(AudioInputStream inputAudio) {
	//		try {
	//			AudioFormat format = inputAudio.getFormat();
	//			int bytesPerFrame = format.getFrameSize();
	//			float sampleRate = format.getSampleRate();
	//			int delayMilliseconds = 300; // Delay time in milliseconds
	//			int delayBytes = (int) ((delayMilliseconds / 1000.0) * sampleRate * bytesPerFrame);
	//
	//			// Create a circular buffer to hold the delay
	//			byte[] delayBuffer = new byte[delayBytes];
	//			int delayBufferPos = 0;
	//
	//			// Read the entire stream into memory (not efficient for large files)
	//			byte[] inputBytes = inputAudio.readAllBytes();
	//			byte[] outputBytes = new byte[inputBytes.length];
	//
	//			// Apply the echo effect
	//			for (int i = 0; i < inputBytes.length; i++) {
	//				// Mix current sample and delayed sample
	//				int currentSample = inputBytes[i];
	//				int delayedSample = delayBuffer[delayBufferPos];
	//
	//				// Simple mix: average the current sample and the delayed sample
	//				outputBytes[i] = (byte) ((currentSample + delayedSample) / 2);
	//
	//				// Update the delay buffer
	//				delayBuffer[delayBufferPos] = (byte) currentSample;
	//				delayBufferPos = (delayBufferPos + 1) % delayBytes;
	//			}
	//
	//			// Convert the output bytes back into an AudioInputStream
	//			ByteArrayInputStream byteArrayInputStream = new ByteArrayInputStream(outputBytes);
	//			return new AudioInputStream(byteArrayInputStream, format, outputBytes.length / bytesPerFrame);
	//		} catch (Exception e) {
	//			e.printStackTrace();
	//			return null;
	//		}
	//	}
	//
	//	public double[] bytesToDouble(byte[] byteArray, AudioFormat format) {
	//		double[] doubleArray = new double[byteArray.length / 2];
	//		for (int i = 0; i < doubleArray.length; i++) {
	//			int sample = (byteArray[2 * i] & 0xFF) | (byteArray[2 * i + 1] << 8);
	//			doubleArray[i] = sample / 32768.0; // Normalize to -1.0 to 1.0 for 16-bit audio
	//		}
	//		return doubleArray;
	//	}
	//
	//	public byte[] doubleToBytes(double[] doubleArray, AudioFormat format) {
	//		byte[] byteArray = new byte[doubleArray.length * 2];
	//		for (int i = 0; i < doubleArray.length; i++) {
	//			int sample = (int) (doubleArray[i] * 32768.0);
	//			byteArray[2 * i] = (byte) (sample & 0xFF);
	//			byteArray[2 * i + 1] = (byte) ((sample >> 8) & 0xFF);
	//		}
	//		return byteArray;
	//	}

	//	private byte[] addThoughtEffect(byte[] inputAudio) throws UnsupportedAudioFileException, LineUnavailableException {
	//		// Convert byte array to an AudioInputStream
	//		ByteArrayInputStream inputStream = new ByteArrayInputStream(inputAudio);
	//		AudioInputStream audioStream = new AudioInputStream(inputStream, this.format, inputAudio.length / this.format.getFrameSize());
	//
	//		// Set up TarsosDSP audio processing
	//		TarsosDSPAudioFormat tarsosFormat = new TarsosDSPAudioFormat(this.format.getSampleRate(), this.format.getSampleSizeInBits(),
	//			this.format.getChannels(), this.format.getEncoding().equals(AudioFormat.Encoding.PCM_SIGNED),
	//			this.format.isBigEndian());
	//		AudioDispatcher dispatcher = new AudioDispatcher(new UniversalAudioInputStream(audioStream, tarsosFormat), 1024, 0);
	//
	//		// Apply effects here
	//
	//		// Echo effect (using delay as a simple approximation)
	////		float delayTimeInSeconds = 10f; // Adjust as needed
	////		float decay = 50f; // Decay for echo effect
	////		dispatcher.addAudioProcessor(new DelayEffect(delayTimeInSeconds, decay, this.format.getSampleRate()));
	//
	////		// EQ effect to simulate the muffled sound of thoughts
	////		// This uses a high-pass and low-pass filter to mimic EQ adjustments
	////		float highPassFreq = 300; // High-pass filter cutoff frequency
	////		float lowPassFreq = 3000; // Low-pass filter cutoff frequency
	////		dispatcher.addAudioProcessor(new HighPass(highPassFreq, this.format.getSampleRate()));
	////		dispatcher.addAudioProcessor(new LowPassFS(lowPassFreq, this.format.getSampleRate()));
	//
	//		// Reverb effect: TarsosDSP might not have a direct reverb effect,
	//		// so consider combining multiple delays or using external libraries/effects if necessary.
	//
	//		ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
	//		dispatcher.addAudioProcessor(new AudioProcessor() {
	//			@Override
	//			public boolean process(AudioEvent audioEvent) {
	//				byte[] audioBytes = audioEvent.getByteBuffer();
	//				outputStream.write(audioBytes, 0, audioEvent.getBufferSize());
	//				return true;
	//			}
	//
	//			@Override
	//			public void processingFinished() {
	//			}
	//		});
	//
	//		dispatcher.run();
	//
	//		return outputStream.toByteArray();
	//	}


}

