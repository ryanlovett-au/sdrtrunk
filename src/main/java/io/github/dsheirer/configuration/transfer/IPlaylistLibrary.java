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
import java.nio.file.Path;
import java.util.List;

/**
 * Stored playlists and their console layout files, as used by the configuration export and import.
 */
public interface IPlaylistLibrary
{
    /**
     * Stored playlists, ordered by name
     */
    List<PlaylistRecord> getPlaylists() throws PlaylistStoreException;

    /**
     * Name of the loaded playlist, or null when no playlist is loaded
     */
    String getActivePlaylistName();

    /**
     * Playlist file content of the playlist, including the latest changes when it is the active playlist
     */
    byte[] exportPlaylist(String name) throws PlaylistStoreException;

    /**
     * Imports playlist file content as a new playlist
     */
    PlaylistRecord importPlaylist(byte[] xml, String name) throws PlaylistStoreException;

    /**
     * Renames the playlist and its console layout file
     */
    void renamePlaylist(String name, String newName) throws PlaylistStoreException;

    /**
     * Deletes the playlist, which can't be the active playlist
     */
    void deletePlaylist(String name) throws PlaylistStoreException;

    /**
     * Saves the current playlist, then loads the named playlist and makes it the active playlist
     */
    void selectPlaylist(String name) throws PlaylistStoreException;

    /**
     * Console layout file path for the playlist
     */
    Path getConsoleLayoutPath(String name);
}
