/*
 * *****************************************************************************
 * Copyright (C) 2026 Ryan Lovett
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 * ****************************************************************************
 */
package io.github.dsheirer.configuration.transfer;

import io.github.dsheirer.database.playlist.PlaylistRecord;
import io.github.dsheirer.playlist.PlaylistManager;
import io.github.dsheirer.playlist.PlaylistStore.PlaylistStoreException;
import io.github.dsheirer.source.tuner.configuration.TunerConfigurationManager;
import io.github.dsheirer.source.tuner.configuration.TunerConfigurationState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.function.Supplier;
import java.util.prefs.Preferences;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Configuration export and import for moving a whole setup (playlists with console layouts, tuner settings and
 * application preferences) to another computer.  Connects the bundle reader/writer to the running application.
 */
public class ConfigurationTransferService
{
    private static final Logger mLog = LoggerFactory.getLogger(ConfigurationTransferService.class);

    private final PlaylistManager mPlaylistManager;
    private final TunerConfigurationManager mTunerConfigurationManager;
    private final Supplier<Preferences> mPreferencesRoot;

    /**
     * Constructs an instance that uses the user preferences store.
     * @param playlistManager for the playlists
     * @param tunerConfigurationManager for tuner settings
     */
    public ConfigurationTransferService(PlaylistManager playlistManager,
                                        TunerConfigurationManager tunerConfigurationManager)
    {
        this(playlistManager, tunerConfigurationManager, PreferenceTransfer::getUserPreferencesRoot);
    }

    /**
     * Constructs an instance
     * @param playlistManager for the playlists
     * @param tunerConfigurationManager for tuner settings
     * @param preferencesRoot supplies the sdrtrunk preferences root node
     */
    public ConfigurationTransferService(PlaylistManager playlistManager,
                                        TunerConfigurationManager tunerConfigurationManager,
                                        Supplier<Preferences> preferencesRoot)
    {
        mPlaylistManager = playlistManager;
        mTunerConfigurationManager = tunerConfigurationManager;
        mPreferencesRoot = preferencesRoot;
    }

    /**
     * Version of this application from the jar manifest, or null when not available (e.g. development builds).
     */
    public static String getApplicationVersion()
    {
        Package classPackage = ConfigurationTransferService.class.getPackage();
        return classPackage != null ? classPackage.getImplementationVersion() : null;
    }

    /**
     * Stored playlists, with the current playlist first.
     * @throws PlaylistStoreException if the playlists can't be read
     */
    public List<PlaylistInfo> getPlaylists() throws PlaylistStoreException
    {
        String current = mPlaylistManager.getActivePlaylistName();
        List<PlaylistInfo> playlists = new ArrayList<>();

        for(PlaylistRecord playlist: mPlaylistManager.getPlaylists())
        {
            boolean isCurrent = playlist.name().equals(current);
            playlists.add(isCurrent ? 0 : playlists.size(), new PlaylistInfo(playlist.name(), isCurrent,
                Files.isRegularFile(mPlaylistManager.getConsoleLayoutPath(playlist.name()))));
        }

        return playlists;
    }

    /**
     * File names of the bundle playlists that would replace a stored playlist.
     * @throws PlaylistStoreException if the playlists can't be read
     */
    public List<String> getExistingPlaylists(Collection<String> fileNames) throws PlaylistStoreException
    {
        return PlaylistImporter.getExistingPlaylists(fileNames, mPlaylistManager);
    }

    /**
     * Tuner settings that would be exported.
     */
    public TunerConfigurationState getTunerState()
    {
        return mTunerConfigurationManager.getTransferableState();
    }

    /**
     * Application preferences that would be exported.
     * @throws IOException if the preferences can't be read
     */
    public Map<String,Map<String,String>> getPreferences() throws IOException
    {
        return PreferenceTransfer.exportPreferences(mPreferencesRoot.get());
    }

    /**
     * Exports the selected configuration to a bundle file.  Pending playlist and console layout changes are saved
     * first.
     *
     * @param bundlePath for the bundle (zip) file
     * @param playlists names of the playlists to export
     * @param tuners to include tuner settings
     * @param preferences to include application preferences
     * @return export result
     * @throws IOException if the bundle can't be written
     */
    public ConfigurationExporter.ExportResult export(Path bundlePath, Collection<String> playlists, boolean tuners,
                                                     boolean preferences) throws IOException
    {
        List<ConfigurationExporter.PlaylistSource> sources = new ArrayList<>();

        try
        {
            mPlaylistManager.flushPendingSaves();
            String current = mPlaylistManager.getActivePlaylistName();

            for(String name: playlists)
            {
                Path layout = mPlaylistManager.getConsoleLayoutPath(name);
                sources.add(new ConfigurationExporter.PlaylistSource(name, mPlaylistManager.exportPlaylist(name),
                    Files.isRegularFile(layout) ? Files.readAllBytes(layout) : null, name.equals(current)));
            }
        }
        catch(PlaylistStoreException pse)
        {
            throw new IOException(pse.getMessage(), pse);
        }

        ConfigurationExporter.ExportResult result = ConfigurationExporter.export(bundlePath, sources,
            tuners ? getTunerState() : null, preferences ? getPreferences() : null, getApplicationVersion(),
            ZonedDateTime.now());
        mLog.info("Exported configuration to [" + bundlePath + "] - " + result.getSummary().replace('\n', ' '));
        return result;
    }

    /**
     * Imports the selected configuration from the bundle.
     *
     * A stored playlist with the same name as an imported playlist is kept under another name.  When the current
     * playlist is replaced, or the bundle's current playlist is imported, that playlist is loaded as the active playlist
     * (see PlaylistImporter).
     *
     * @param bundle to import
     * @param playlists file names of the bundle playlists to import
     * @param tuners to import tuner settings
     * @param preferences to import application preferences
     * @return import result
     * @throws IOException if the import fails
     */
    public ImportResult importBundle(ConfigurationBundle bundle, Collection<String> playlists, boolean tuners,
                                     boolean preferences) throws IOException
    {
        PlaylistImporter.Result playlistResult = null;

        if(!playlists.isEmpty())
        {
            playlistResult = PlaylistImporter.importPlaylists(bundle, playlists, mPlaylistManager,
                PlaylistImporter.createTimestamp());
        }

        Integer tunerResult = null;

        if(tuners && bundle.hasTunerState())
        {
            tunerResult = mTunerConfigurationManager.importState(bundle.getTunerState());
        }

        PreferenceTransfer.ImportResult preferenceResult = null;

        if(preferences && bundle.hasPreferences())
        {
            preferenceResult = PreferenceTransfer.importPreferences(mPreferencesRoot.get(), bundle.getPreferences());
        }

        ImportResult result = new ImportResult(playlistResult, tunerResult, preferenceResult);
        mLog.info("Imported configuration - " + result.getSummary().replace('\n', ' '));
        return result;
    }

    /**
     * Playlist that can be exported
     * @param name of the playlist
     * @param current indicates if this is the current playlist
     * @param consoleLayout indicates if the playlist has a console layout file
     */
    public record PlaylistInfo(String name, boolean current, boolean consoleLayout)
    {
    }

    /**
     * Import result
     * @param playlists playlist import result or null when no playlists were imported
     * @param tuners count of the imported tuner configurations or null when tuner settings were not imported
     * @param preferences preference import result or null when preferences were not imported
     */
    public record ImportResult(PlaylistImporter.Result playlists, Integer tuners,
                               PreferenceTransfer.ImportResult preferences)
    {
        /**
         * Summary of the imported content for display to the user
         */
        public String getSummary()
        {
            StringBuilder sb = new StringBuilder();

            if(playlists != null)
            {
                sb.append("Playlists imported:\n");

                for(String name: playlists.imported())
                {
                    sb.append("  ").append(name);

                    if(name.equals(playlists.active()))
                    {
                        sb.append(" (now the active playlist)");
                    }

                    sb.append("\n");
                }

                if(!playlists.backups().isEmpty())
                {
                    sb.append("The replaced playlists are kept as:\n");

                    for(String name: playlists.backups())
                    {
                        sb.append("  ").append(name).append("\n");
                    }
                }
            }
            else
            {
                sb.append("Playlists: none imported\n");
            }

            sb.append("\n");

            if(tuners != null)
            {
                sb.append("Tuner settings: ").append(tuners).append(" tuner(s) imported.\n")
                    .append("The next tuner of the same type that you plug in uses them.  If the tuner is plugged in ")
                    .append("now, unplug and replug it, or restart sdrtrunk.\n");
            }
            else
            {
                sb.append("Tuner settings: not imported\n");
            }

            sb.append("\n");

            if(preferences != null)
            {
                sb.append("Application preferences: ").append(preferences.imported()).append(" setting(s) imported");

                if(!preferences.ignored().isEmpty())
                {
                    sb.append(", ").append(preferences.ignored().size()).append(" ignored");
                }

                sb.append(".\nRestart sdrtrunk for the imported preferences to take effect.\n");
            }
            else
            {
                sb.append("Application preferences: not imported\n");
            }

            return sb.toString();
        }
    }
}
