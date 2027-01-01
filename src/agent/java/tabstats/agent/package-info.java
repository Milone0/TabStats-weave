/**
 * Gets TabStats into Lunar Client. Everything that depends on how Lunar works is in this package, and
 * nothing else is: the rest of the mod only knows {@code tabstats.event}.
 *
 * <p>When a Lunar update breaks TabStats, {@code ~/.tabstats/agent.log} says where to look:
 *
 * <table>
 * <tr><th>The log</th><th>Fix in</th></tr>
 * <tr><td>ends before "TabStats is in the game"</td><td>{@link tabstats.agent.Lunar}: the class loader or the start
 *     of the game is different</td></tr>
 * <tr><td>says "MISSING" for a hook, or has no line for one</td><td>{@link tabstats.agent.MinecraftHooks}: the
 *     method has another name, or its class is loaded some other way</td></tr>
 * <tr><td>is not there, or has only lines of the launcher</td><td>{@link tabstats.agent.Launcher}, or the
 *     {@code -javaagent} argument is missing</td></tr>
 * </table>
 *
 * <p>In the jar, {@code Launcher} lies on its own, next to {@code inner/agent.jar} (this package and ASM) and
 * {@code inner/mod.jar} (the mod). An update replaces both inner jars, so all but the Launcher can be fixed by one.
 */
package tabstats.agent;
