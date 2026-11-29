package com.romte.braindeadfarmrun.data;

/** A bank the route can use as a supply stop between two run parts. */
public final class BankStop
{
	private final String name;
	private final int x;
	private final int y;
	private final int plane;

	public BankStop(String name, int x, int y, int plane)
	{
		this.name = name;
		this.x = x;
		this.y = y;
		this.plane = plane;
	}

	public String getName()
	{
		return name;
	}

	public int getX()
	{
		return x;
	}

	public int getY()
	{
		return y;
	}

	public int getPlane()
	{
		return plane;
	}
}
