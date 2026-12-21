package dev.phyce.naturalspeech.enums;

import lombok.Getter;
import net.runelite.api.coords.WorldPoint;

@Getter
public enum Locations {
	GRAND_EXCHANGE(new WorldPoint(3148, 3506, 0), new WorldPoint(3181, 3473, 0)),
	MASTERING_MIXOLOGY(new WorldPoint(1344, 9343, 0), new WorldPoint(1407, 9280, 0));

	private final WorldPoint start;
	private final WorldPoint end;

	Locations(WorldPoint start, WorldPoint end) {
		this.start = start;
		this.end = end;
	}

	public boolean isWorldPointInside2D(WorldPoint worldPoint) {
		return isWorldPointInside2D(worldPoint, start, end);
	}

	public static boolean isWorldPointInside2D(WorldPoint position, WorldPoint start, WorldPoint end) {
		int minX = Math.min(start.getX(), end.getX());
		int maxX = Math.max(start.getX(), end.getX());
		int minY = Math.min(start.getY(), end.getY());
		int maxY = Math.max(start.getY(), end.getY());

		return position.getX() >= minX && position.getX() <= maxX
			&& position.getY() >= minY && position.getY() <= maxY;
	}

	public static boolean inGrandExchange(WorldPoint position) {
		return Locations.GRAND_EXCHANGE.isWorldPointInside2D(position);
	}

	public static boolean inMasteringMixology(WorldPoint position) {
		return Locations.MASTERING_MIXOLOGY.isWorldPointInside2D(position);
	}
}