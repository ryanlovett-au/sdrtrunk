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

import io.github.dsheirer.alias.Alias;
import io.github.dsheirer.alias.AliasList;
import io.github.dsheirer.alias.id.talkgroup.Talkgroup;
import io.github.dsheirer.module.decode.traffic.TrafficChannelManager;
import io.github.dsheirer.protocol.Protocol;

/**
 * Console with the talkgroup filter active and an alias for one talkgroup, for testing traffic channel managers.
 */
public class ConsoleFilterFixture
{
    private final ConsoleLayoutManager mLayoutManager = new ConsoleLayoutManager();
    private final AliasList mAliasList = new AliasList("test");
    private final Alias mAlias = new Alias("Talkgroup");
    private final String mGroupId;

    /**
     * Constructs an instance without a console card for the talkgroup.
     */
    public ConsoleFilterFixture(Protocol protocol, int talkgroup)
    {
        mAlias.addAliasID(new Talkgroup(protocol, talkgroup));
        mAliasList.addAlias(mAlias);
        mLayoutManager.setConsoleModeEnabled(true);
        mLayoutManager.setTalkgroupFilterEnabled(true);
        mGroupId = mLayoutManager.addGroup("Group").getId();
    }

    public Alias getAlias()
    {
        return mAlias;
    }

    public ConsoleLayoutManager getLayoutManager()
    {
        return mLayoutManager;
    }

    /**
     * Applies the alias list and the console talkgroup filter to the traffic channel manager.
     */
    public void applyTo(TrafficChannelManager manager)
    {
        manager.setConsoleCardResolver(new ConsoleCardResolver(mLayoutManager), mAliasList);
    }

    /**
     * Adds a console card for the talkgroup.
     */
    public void addCard()
    {
        mLayoutManager.addCard(mGroupId, mAlias.getUuid());
    }
}
