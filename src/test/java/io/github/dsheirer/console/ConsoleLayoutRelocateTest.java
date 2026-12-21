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
package io.github.dsheirer.console;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Tests for moving the console layout file when the playlist is renamed.
 */
public class ConsoleLayoutRelocateTest
{
    @TempDir
    Path mTempDir;

    @Test
    public void relocateSavesPendingChangesAndMovesTheFile() throws Exception
    {
        Path original = ConsoleLayoutManager.getLayoutPath(mTempDir, "default");
        Path renamed = ConsoleLayoutManager.getLayoutPath(mTempDir, "Fire/Police");
        assertEquals("default.console.json", original.getFileName().toString());
        assertEquals("Fire_Police.console.json", renamed.getFileName().toString());

        ConsoleLayoutManager manager = new ConsoleLayoutManager();
        manager.load(original);
        manager.addGroup("Pending");
        assertTrue(manager.isSavePending());

        manager.relocate(renamed);
        assertFalse(manager.isSavePending());
        assertEquals(renamed, manager.getLayoutPath());
        assertFalse(Files.exists(original));
        assertTrue(Files.readString(renamed).contains("Pending"));

        //Later changes are saved to the new file
        manager.addGroup("After rename");
        manager.saveNow();
        assertFalse(Files.exists(original));
        assertTrue(Files.readString(renamed).contains("After rename"));
        manager.shutdown();
    }
}
