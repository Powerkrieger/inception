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
package de.tudarmstadt.ukp.inception.log.adapter;

import static de.tudarmstadt.ukp.inception.support.json.JSONUtil.toJsonString;

import java.util.Map;

import org.springframework.stereotype.Component;

import de.tudarmstadt.ukp.inception.ui.core.activity.UserActivityEvent;

@Component
public class UserActivityEventAdapter
    implements EventLoggingAdapter<UserActivityEvent>
{
    @Override
    public boolean accepts(Class<?> aEvent)
    {
        return UserActivityEvent.class.isAssignableFrom(aEvent);
    }

    @Override
    public String getUser(UserActivityEvent aEvent)
    {
        return aEvent.getSessionOwner();
    }

    @Override
    public long getProject(UserActivityEvent aEvent)
    {
        return aEvent.getProject() != null ? aEvent.getProject().getId() : -1;
    }

    @Override
    public long getDocument(UserActivityEvent aEvent)
    {
        return aEvent.getDocument() != null ? aEvent.getDocument().getId() : -1;
    }

    @Override
    public String getAnnotator(UserActivityEvent aEvent)
    {
        return aEvent.getDocumentOwner();
    }

    @Override
    public String getDetails(UserActivityEvent aEvent) throws Exception
    {
        return toJsonString(Map.of("page", aEvent.getPage()));
    }
}
