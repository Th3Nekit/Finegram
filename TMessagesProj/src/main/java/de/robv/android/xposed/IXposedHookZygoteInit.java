/* Modifications Copyright (C) 2026 Th3Nekit https://t.me/th3nek1t_projects */

package de.robv.android.xposed;

public interface IXposedHookZygoteInit extends IXposedMod {
	void initZygote(StartupParam startupParam) throws Throwable;

	final class StartupParam {
		public StartupParam() {}

		public String modulePath;

		public boolean startsSystemServer;
	}
}
