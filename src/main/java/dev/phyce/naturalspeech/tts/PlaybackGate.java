package dev.phyce.naturalspeech.tts;

import java.util.ArrayDeque;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.function.IntSupplier;

/**
 * Limits how many audio queues may play at the same time.
 * <p>
 * The limit is read on every acquire, so it can change at runtime: 0 means no limit,
 * 1 plays one message at a time. Waiters are served first come, first served.
 * Dialog and the voice explorer are never held back and don't count towards the limit.
 */
public class PlaybackGate {

	private static final Hold PASSTHROUGH = () -> {};
	private static final Set<String> UNQUEUED = Set.of(MagicUsernames.DIALOG, MagicUsernames.VOICE_EXPLORER);
	// Waiters re-check the limit this often, so raising or removing it lets them through without a release.
	private static final long RECHECK_MILLIS = 250;

	private final IntSupplier maxVoices;
	private final IntSupplier maxQueueSize;

	// Guarded by this
	private final ArrayDeque<Object> waiters = new ArrayDeque<>();
	private int playing = 0;

	/**
	 * @param maxVoices how many queues may play at once, 0 for no limit
	 * @param maxQueueSize how many messages may be pending while a limit is active
	 */
	public PlaybackGate(IntSupplier maxVoices, IntSupplier maxQueueSize) {
		this.maxVoices = maxVoices;
		this.maxQueueSize = maxQueueSize;
	}

	public static PlaybackGate disabled() {
		return new PlaybackGate(() -> 0, () -> Integer.MAX_VALUE);
	}

	public boolean isQueued(String queueName) {
		return isLimited() && !UNQUEUED.contains(queueName);
	}

	public boolean isBacklogged(int pending) {
		return isLimited() && pending >= maxQueueSize.getAsInt();
	}

	private boolean isLimited() {
		return maxVoices.getAsInt() > 0;
	}

	/**
	 * Blocks until the queue may play. Like {@code Lock.lock()}, this is not interruptible;
	 * an interrupt received while waiting is restored before returning.
	 */
	public Hold acquire(String queueName) {
		if (!isQueued(queueName)) return PASSTHROUGH;

		Object ticket = new Object();
		boolean interrupted = false;
		synchronized (this) {
			waiters.addLast(ticket);
			try {
				while (true) {
					int limit = maxVoices.getAsInt();
					// limit removed while waiting
					if (limit <= 0) return PASSTHROUGH;
					if (waiters.peekFirst() == ticket && playing < limit) break;

					try {
						TimeUnit.MILLISECONDS.timedWait(this, RECHECK_MILLIS);
					} catch (InterruptedException e) {
						interrupted = true;
					}
				}
				playing++;
				return new CountedHold();
			} finally {
				waiters.remove(ticket);
				// the next waiter may now be at the front
				notifyAll();
				if (interrupted) Thread.currentThread().interrupt();
			}
		}
	}

	private synchronized void release() {
		playing--;
		notifyAll();
	}

	private class CountedHold implements Hold {
		private boolean closed = false;

		@Override
		public void close() {
			if (closed) return;
			closed = true;
			release();
		}
	}

	public interface Hold extends AutoCloseable {
		@Override
		void close();
	}
}
