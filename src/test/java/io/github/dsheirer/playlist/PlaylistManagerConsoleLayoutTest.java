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
package io.github.dsheirer.playlist;

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasModel;
import io.github.dsheirer.console.ConsoleGroup;
import io.github.dsheirer.console.ConsoleLayoutManager;
import io.github.dsheirer.database.DatabaseConfiguration;
import io.github.dsheirer.database.DatabaseManager;
import io.github.dsheirer.database.DatabaseType;
import io.github.dsheirer.icon.IconModel;
import io.github.dsheirer.module.log.EventLogManager;
import io.github.dsheirer.settings.Setting;
import io.github.dsheirer.settings.Settings;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests that the console layout file follows its playlist, now that playlists are stored in the database.
 */
public class PlaylistManagerConsoleLayoutTest
{
    @TempDir
    Path mTempDir;

    private Settings mSettings;
    private DatabaseManager mDatabaseManager;
    private PlaylistManager mPlaylistManager;

    @BeforeEach
    void setUp()
    {
        clearSettings();
        mSettings = new Settings();
        mSettings.getDirectorySettings().setDirectoryApplicationRoot(mTempDir);
        mSettings.getDatabaseSettings().setDatabaseConfiguration(new DatabaseConfiguration(DatabaseType.H2, "", 0, "",
            DatabaseConfiguration.DEFAULT_SCHEMA, "", ""));
    }

    @AfterEach
    void tearDown()
    {
        if(mPlaylistManager != null)
        {
            mPlaylistManager.stop();
            mPlaylistManager.getConsoleLayoutManager().shutdown();
        }

        if(mDatabaseManager != null)
        {
            mDatabaseManager.stop();
        }

        mSettings.getDirectorySettings().resetDirectoryApplicationRoot();
        clearSettings();
    }

    private static void clearSettings()
    {
        for(Setting setting: List.of(Setting.PLAYLIST_ACTIVE, Setting.PLAYLIST_LIST, Setting.PLAYLIST_PATH,
            Setting.DATABASE_TYPE, Setting.DATABASE_SCHEMA))
        {
            setting.remove();
        }
    }

    /**
     * Creates a playlist file with one alias and its console layout file with a card for the alias, as earlier versions
     * stored them.
     * @return uuid of the alias
     */
    private static String createPlaylistFile(Path file) throws Exception
    {
        Files.createDirectories(file.getParent());
        Alias alias = new Alias("Fire Dispatch");
        alias.setAliasListName("Test");
        PlaylistV2 playlist = new PlaylistV2();
        playlist.getAliases().add(alias);
        PlaylistCodec.writeFile(playlist, file);

        AliasModel aliasModel = new AliasModel();
        aliasModel.addAlias(alias);
        ConsoleLayoutManager layoutManager = new ConsoleLayoutManager();
        layoutManager.setAliasModel(aliasModel);
        layoutManager.load(ConsoleLayoutManager.getSidecarPath(file));
        ConsoleGroup group = layoutManager.addGroup("Fire");
        layoutManager.addCard(group.getId(), alias.getUuid());
        layoutManager.shutdown();
        return alias.getUuid();
    }

    private void startPlaylistManager()
    {
        mDatabaseManager = new DatabaseManager(mSettings);
        mDatabaseManager.start();
        AliasModel aliasModel = new AliasModel();
        mPlaylistManager = new PlaylistManager(mSettings, null, aliasModel, new EventLogManager(aliasModel, mSettings),
            new IconModel(), mDatabaseManager);
        mPlaylistManager.init();
    }

    private void assertLinkedCard(String uuid)
    {
        ConsoleLayoutManager layoutManager = mPlaylistManager.getConsoleLayoutManager();
        assertEquals(1, layoutManager.getLayout().getGroups().size());
        assertEquals(1, layoutManager.getLayout().getGroups().getFirst().getCards().size());
        assertEquals(uuid, layoutManager.getLayout().getGroups().getFirst().getCards().getFirst().getAliasUuid());
        assertTrue(layoutManager.isCardLinked(layoutManager.getLayout().getGroups().getFirst().getCards().getFirst()
            .getId()));
    }

    @Test
    void importedPlaylistFileKeepsItsConsoleLayout() throws Exception
    {
        Path file = mSettings.getDirectorySettings().getDirectoryPlaylist().resolve("default.xml");
        String uuid = createPlaylistFile(file);
        byte[] original = Files.readAllBytes(file);

        startPlaylistManager();

        assertEquals("default", mPlaylistManager.getActivePlaylistName());
        assertLinkedCard(uuid);
        assertArrayEquals(original, Files.readAllBytes(file), "The playlist file of the earlier version isn't changed");
    }

    @Test
    void layoutOfPlaylistFileInAnotherDirectoryIsAdopted() throws Exception
    {
        Path file = mTempDir.resolve("elsewhere").resolve("county.xml");
        String uuid = createPlaylistFile(file);
        Setting.PLAYLIST_PATH.put(file.toString());

        startPlaylistManager();

        assertEquals("county", mPlaylistManager.getActivePlaylistName());
        assertLinkedCard(uuid);
        assertTrue(Files.exists(mPlaylistManager.getConsoleLayoutPath("county")));
        assertTrue(Files.exists(ConsoleLayoutManager.getSidecarPath(file)), "The original layout file is kept");
    }

    @Test
    void layoutFollowsRenameCopyExportImportAndDelete() throws Exception
    {
        String uuid = createPlaylistFile(mSettings.getDirectorySettings().getDirectoryPlaylist().resolve("default.xml"));
        startPlaylistManager();

        mPlaylistManager.renamePlaylist("default", "County");
        assertLinkedCard(uuid);
        assertFalse(Files.exists(mPlaylistManager.getConsoleLayoutPath("default")));
        assertTrue(Files.exists(mPlaylistManager.getConsoleLayoutPath("County")));

        mPlaylistManager.copyPlaylist("County", "County copy");
        mPlaylistManager.selectPlaylist("County copy");
        assertLinkedCard(uuid);

        Path exported = Files.createDirectories(mTempDir.resolve("export")).resolve("moved.xml");
        mPlaylistManager.exportPlaylist("County", exported);
        assertTrue(Files.exists(ConsoleLayoutManager.getSidecarPath(exported)));
        mPlaylistManager.importPlaylist(exported, "Imported");
        mPlaylistManager.selectPlaylist("Imported");
        assertLinkedCard(uuid);

        //A new playlist with the name of a deleted playlist doesn't start with the deleted playlist's layout
        mPlaylistManager.deletePlaylist("County copy");
        mPlaylistManager.createPlaylist("County copy");
        mPlaylistManager.selectPlaylist("County copy");
        assertTrue(mPlaylistManager.getConsoleLayoutManager().getLayout().getGroups().isEmpty());
    }
}
