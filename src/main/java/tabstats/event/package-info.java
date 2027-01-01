/**
 * What the mod hears from the game. {@link tabstats.event.GameHooks} is called from inside Minecraft, by the
 * lines {@code tabstats.agent.MinecraftHooks} puts there, and passes it on to the listeners over the
 * {@link tabstats.event.EventBus}. Nothing here knows about Lunar.
 */
package tabstats.event;
