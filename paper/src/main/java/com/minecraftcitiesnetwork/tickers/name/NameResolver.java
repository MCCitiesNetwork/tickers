package com.minecraftcitiesnetwork.tickers.name;

import com.minecraftcitiesnetwork.tickers.api.NameResolverApi;

/**
 * The name resolver as the plugin's own classes know it. It adds nothing to the api's interface:
 * the separate name keeps the plugin's code from depending on which source is behind it.
 */
public interface NameResolver extends NameResolverApi {
}
