/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package de.robv.android.xposed.callbacks;

public interface IXUnhook<T> {
	T getCallback();

	void unhook();
}
