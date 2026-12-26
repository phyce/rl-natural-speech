package dev.phyce.naturalspeech.tts;

import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.BooleanSupplier;
import java.util.function.IntSupplier;

public class PlaybackGate {

	private static final Hold PASSTHROUGH = () -> {};
	private static final Set<String> UNQUEUED = Set.of(MagicUsernames.DIALOG, MagicUsernames.VOICE_EXPLORER, MagicUsernames.BOOK);
	private static final long BETWEEN_BOOK_PIECES_MILLIS = 2000;
	private static final float SILENT_VOLUME = -80f;
	private static final double DECIBELS_TO_SOUND_HALF_AS_LOUD = 10;

	private final ReentrantLock lock = new ReentrantLock(true);
	private final BooleanSupplier enabled;
	private final IntSupplier maxQueueSize;
	private final BooleanSupplier muteOthersDuringNarration;
	private final IntSupplier othersVolumeDuringNarration;
	private final AtomicInteger narrationsPlaying = new AtomicInteger();
	private volatile boolean readingBook;
	private volatile long bookPieceEndedAt;

	public PlaybackGate(BooleanSupplier enabled, IntSupplier maxQueueSize,
						BooleanSupplier muteOthersDuringNarration, IntSupplier othersVolumeDuringNarration) {
		this.enabled = enabled;
		this.maxQueueSize = maxQueueSize;
		this.muteOthersDuringNarration = muteOthersDuringNarration;
		this.othersVolumeDuringNarration = othersVolumeDuringNarration;
	}

	public static PlaybackGate disabled() {
		return new PlaybackGate(() -> false, () -> Integer.MAX_VALUE, () -> false, () -> 100);
	}

	public boolean isQueued(String queueName) {
		return enabled.getAsBoolean() && !UNQUEUED.contains(queueName);
	}

	public boolean isBacklogged(int pending) {
		return enabled.getAsBoolean() && pending >= maxQueueSize.getAsInt();
	}

	public Hold acquire(String queueName) {
		if (!isQueued(queueName)) return PASSTHROUGH;

		lock.lock();
		return lock::unlock;
	}

	public void narrationStarted() {
		narrationsPlaying.incrementAndGet();
	}

	public void narrationFinished(String queueName) {
		if (MagicUsernames.BOOK.equals(queueName)) bookPieceEndedAt = System.currentTimeMillis();
		narrationsPlaying.decrementAndGet();
	}

	public void setReadingBook(boolean readingBook) {
		this.readingBook = readingBook;
	}

	public float otherVoiceVolume(float volume) {
		if (!isNarrating()) return volume;
		if (muteOthersDuringNarration.getAsBoolean()) return SILENT_VOLUME;

		int percent = othersVolumeDuringNarration.getAsInt();
		if (percent >= 100) return volume;
		if (percent <= 0) return SILENT_VOLUME;

		double timesHalved = Math.log(100.0 / percent) / Math.log(2);
		return volume - (float) (timesHalved * DECIBELS_TO_SOUND_HALF_AS_LOUD);
	}

	private boolean isNarrating() {
		if (narrationsPlaying.get() > 0) return true;
		return readingBook && System.currentTimeMillis() - bookPieceEndedAt < BETWEEN_BOOK_PIECES_MILLIS;
	}

	public interface Hold extends AutoCloseable {
		@Override
		void close();
	}
}
