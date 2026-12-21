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
import io.github.dsheirer.playlist.PlaylistStore.PlaylistStoreException;
import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Imports playlists (and their console layouts) from a configuration bundle into the stored playlists.  An existing
 * playlist with the same name is kept: it is renamed, together with its console layout, to
 * '[name] (before import [timestamp])'.
 */
public final class PlaylistImporter
{
    private static final DateTimeFormatter BACKUP_TIMESTAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH.mm.ss");
    private static final String TEMPORARY_FILE_SUFFIX = ".tmp";

    private PlaylistImporter()
    {
    }

    /**
     * Creates a backup timestamp for the current time.
     */
    public static String createTimestamp()
    {
        return LocalDateTime.now().format(BACKUP_TIMESTAMP);
    }

    /**
     * Name of the stored playlist for a playlist file name in a bundle: the file name without the extension.
     * @param fileName of the playlist (validated bundle name)
     */
    public static String getPlaylistName(String fileName)
    {
        return fileName.endsWith(ConfigurationBundle.PLAYLIST_EXTENSION) ?
            fileName.substring(0, fileName.length() - ConfigurationBundle.PLAYLIST_EXTENSION.length()) : fileName;
    }

    /**
     * File names of the bundle playlists that have the name of a stored playlist that isn't empty.
     * @param fileNames of the playlists to import
     * @param library with the stored playlists
     */
    public static List<String> getExistingPlaylists(Collection<String> fileNames, IPlaylistLibrary library)
        throws PlaylistStoreException
    {
        Set<String> stored = new HashSet<>();

        for(PlaylistRecord playlist: library.getPlaylists())
        {
            if(!isEmpty(playlist))
            {
                stored.add(playlist.name());
            }
        }

        return fileNames.stream().filter(fileName -> stored.contains(getPlaylistName(fileName))).toList();
    }

    /**
     * Imports the playlists and console layouts.
     *
     * The bundle's current playlist becomes the active playlist when it is imported.  Otherwise, when the active
     * playlist is replaced, the imported playlist that replaces it becomes the active playlist.
     *
     * @param bundle containing the playlists
     * @param fileNames of the playlists to import
     * @param library with the stored playlists
     * @param timestamp for the names of replaced playlists (see createTimestamp())
     * @return imported playlists and backups
     * @throws IOException if a playlist can't be imported
     */
    public static Result importPlaylists(ConfigurationBundle bundle, Collection<String> fileNames,
                                         IPlaylistLibrary library, String timestamp) throws IOException
    {
        for(String fileName: fileNames)
        {
            if(!ConfigurationBundle.isValidPlaylistName(fileName) || bundle.getPlaylist(fileName) == null)
            {
                throw new ConfigurationBundleException("The configuration file does not contain playlist [" +
                    fileName + "]");
            }
        }

        List<String> imported = new ArrayList<>();
        List<String> backups = new ArrayList<>();
        List<String> replacedEmpty = new ArrayList<>();
        String current = bundle.getCurrentPlaylist();
        String activate = current != null && fileNames.contains(current) ? getPlaylistName(current) : null;

        try
        {
            for(String fileName: fileNames)
            {
                String name = getPlaylistName(fileName);
                List<PlaylistRecord> stored = library.getPlaylists();
                PlaylistRecord existing = stored.stream().filter(playlist -> playlist.name().equals(name)).findFirst()
                    .orElse(null);
                String backup = null;

                if(existing != null)
                {
                    if(name.equals(library.getActivePlaylistName()) && activate == null)
                    {
                        activate = name;
                    }

                    backup = getBackupName(name, timestamp, stored);
                    library.renamePlaylist(name, backup);
                }

                try
                {
                    library.importPlaylist(bundle.getPlaylist(fileName), name);
                    writeConsoleLayout(library.getConsoleLayoutPath(name), bundle.getConsoleLayout(fileName));
                }
                catch(PlaylistStoreException pse)
                {
                    if(backup != null)
                    {
                        library.renamePlaylist(backup, name);
                    }

                    throw pse;
                }

                imported.add(name);

                if(backup != null)
                {
                    (isEmpty(existing) ? replacedEmpty : backups).add(backup);
                }
            }

            if(activate != null)
            {
                library.selectPlaylist(activate);
            }

            //Don't keep the empty playlist of a new installation
            for(String empty: replacedEmpty)
            {
                library.deletePlaylist(empty);
            }
        }
        catch(PlaylistStoreException pse)
        {
            throw new IOException(pse.getMessage(), pse);
        }

        return new Result(Collections.unmodifiableList(imported), Collections.unmodifiableList(backups), activate);
    }

    private static boolean isEmpty(PlaylistRecord playlist)
    {
        return playlist.channels() == 0 && playlist.aliases() == 0;
    }

    /**
     * Name for a replaced playlist that isn't the name of a stored playlist.
     */
    private static String getBackupName(String name, String timestamp, List<PlaylistRecord> stored)
    {
        String base = name + " (before import " + timestamp;
        String backup = base + ")";

        for(int x = 2; isStored(backup, stored); x++)
        {
            backup = base + " - " + x + ")";
        }

        return backup;
    }

    private static boolean isStored(String name, List<PlaylistRecord> stored)
    {
        return stored.stream().anyMatch(playlist -> playlist.name().equals(name));
    }

    /**
     * Writes the console layout file atomically: writes a temporary file and moves it over the file.  Without a console
     * layout, removes a file that is left from a previous playlist with the same name, so that the imported playlist
     * starts with an empty console layout as it had on the other computer.
     * @param path of the console layout file
     * @param content or null
     */
    private static void writeConsoleLayout(Path path, byte[] content) throws IOException
    {
        if(content == null)
        {
            Files.deleteIfExists(path);
            return;
        }

        Path temporary = path.resolveSibling(path.getFileName().toString() + TEMPORARY_FILE_SUFFIX);
        Files.createDirectories(path.getParent());

        try
        {
            Files.write(temporary, content);

            try
            {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch(AtomicMoveNotSupportedException amnse)
            {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        finally
        {
            Files.deleteIfExists(temporary);
        }
    }

    /**
     * Playlist import result
     * @param imported names of the imported playlists
     * @param backups names that the replaced playlists were renamed to
     * @param active name of the playlist that was loaded as the active playlist, or null when it didn't change
     */
    public record Result(List<String> imported, List<String> backups, String active)
    {
    }
}
