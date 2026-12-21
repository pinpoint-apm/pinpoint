/*
 * Copyright 2019 NAVER Corp.
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.navercorp.pinpoint.realtime.collector.receiver;

import com.navercorp.pinpoint.common.util.CollectionUtils;
import com.navercorp.pinpoint.realtime.dto.CommandType;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * The commands that an agent declared to support. Immutable.
 *
 * @author Woonduk Kang(emeroad)
 */
public final class SupportedCommands {

    private static final SupportedCommands EMPTY = new SupportedCommands(EnumSet.noneOf(CommandType.class));

    private final Set<CommandType> commands;

    private SupportedCommands(Set<CommandType> commands) {
        this.commands = commands;
    }

    /**
     * @param commandCodes the command codes sent by the agent; unknown codes are ignored
     */
    public static SupportedCommands of(List<Integer> commandCodes) {
        if (CollectionUtils.isEmpty(commandCodes)) {
            return EMPTY;
        }

        final Set<CommandType> commands = EnumSet.noneOf(CommandType.class);
        for (Integer commandCode : commandCodes) {
            final CommandType commandType = CommandType.getType(commandCode.shortValue());
            if (commandType != null) {
                commands.add(commandType);
            }
        }
        return new SupportedCommands(commands);
    }

    public boolean isSupported(CommandType commandType) {
        return this.commands.contains(commandType);
    }

    @Override
    public String toString() {
        return this.commands.toString();
    }

}
