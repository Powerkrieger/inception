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

import org.springframework.context.ApplicationEvent;

import de.tudarmstadt.ukp.clarin.webanno.model.Project;
import de.tudarmstadt.ukp.clarin.webanno.model.SourceDocument;

/**
 * Periodic heartbeat sent by a browser tab while its user is actively working in it (tab visible
 * and recent mouse/keyboard/scroll input). Counting the distinct minutes with such an event gives
 * the active time of a user, including time spent reading without clicking.
 */
public class UserActivityEvent
    extends ApplicationEvent
{
    private static final long serialVersionUID = 4431829166453546352L;

    private final String sessionOwner;
    private final Project project;
    private final SourceDocument document;
    private final String documentOwner;
    private final String page;

    public UserActivityEvent(Object aSource, String aSessionOwner, Project aProject,
            SourceDocument aDocument, String aDocumentOwner, String aPage)
    {
        super(aSource);
        sessionOwner = aSessionOwner;
        project = aProject;
        document = aDocument;
        documentOwner = aDocumentOwner;
        page = aPage;
    }

    public UserActivityEvent withProject(Project aProject)
    {
        return new UserActivityEvent(getSource(), sessionOwner, aProject, document, documentOwner,
                page);
    }

    public UserActivityEvent withDocument(SourceDocument aDocument, String aDocumentOwner)
    {
        return new UserActivityEvent(getSource(), sessionOwner,
                aDocument != null ? aDocument.getProject() : project, aDocument, aDocumentOwner,
                page);
    }

    public String getSessionOwner()
    {
        return sessionOwner;
    }

    public Project getProject()
    {
        return project;
    }

    public SourceDocument getDocument()
    {
        return document;
    }

    public String getDocumentOwner()
    {
        return documentOwner;
    }

    /**
     * @return simple class name of the page the heartbeat came from (e.g. AnnotationPage)
     */
    public String getPage()
    {
        return page;
    }
}
