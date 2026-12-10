/*
 * Licensed to the Technische Universität Darmstadt under one
 * or more contributor license agreements.  See the NOTICE file
 * distributed with this work for additional information
 * regarding copyright ownership.  The Technische Universität Darmstadt
 * licenses this file to you under the Apache License, Version 2.0 (the
 * "License"); you may not use this file except in compliance
 * with the License.
 *
 * http://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */
package de.tudarmstadt.ukp.inception.ui.core.activity;

import java.time.Duration;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("ui.activity-heartbeat")
public class UserActivityHeartbeatPropertiesImpl
    implements UserActivityHeartbeatProperties
{
    /**
     * Whether open pages periodically log a UserActivityEvent while their user is active.
     */
    private boolean enabled = true;

    /**
     * How often an active page sends a heartbeat.
     */
    private Duration interval = Duration.ofSeconds(60);

    /**
     * A visible page counts as active for this long after the last mouse, keyboard, scroll or touch
     * input.
     */
    private Duration idleThreshold = Duration.ofMinutes(5);

    @Override
    public boolean isEnabled()
    {
        return enabled;
    }

    public void setEnabled(boolean aEnabled)
    {
        enabled = aEnabled;
    }

    @Override
    public Duration getInterval()
    {
        return interval;
    }

    public void setInterval(Duration aInterval)
    {
        interval = aInterval;
    }

    @Override
    public Duration getIdleThreshold()
    {
        return idleThreshold;
    }

    public void setIdleThreshold(Duration aIdleThreshold)
    {
        idleThreshold = aIdleThreshold;
    }
}
