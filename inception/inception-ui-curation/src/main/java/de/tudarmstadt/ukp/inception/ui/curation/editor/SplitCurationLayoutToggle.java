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
package de.tudarmstadt.ukp.inception.ui.curation.editor;

import static de.tudarmstadt.ukp.inception.curation.settings.CurationManagerPrefs.KEY_CURATION_MANAGER_PREFS;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE;

import org.apache.wicket.AttributeModifier;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.markup.html.WebMarkupContainer;
import org.apache.wicket.markup.html.basic.Label;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.LoadableDetachableModel;
import org.apache.wicket.spring.injection.annot.SpringBean;

import de.tudarmstadt.ukp.clarin.webanno.model.Project;
import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.inception.curation.settings.CurationPageType;
import de.tudarmstadt.ukp.inception.preferences.PreferencesService;
import de.tudarmstadt.ukp.inception.support.lambda.LambdaAjaxLink;
import de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.Layout;

/**
 * Action bar button switching the split curation page between the stacked and the three-column
 * layout. The choice is remembered per user and project; the page reloads to rebuild the editor in
 * the new layout.
 */
public class SplitCurationLayoutToggle
    extends Panel
{
    private static final long serialVersionUID = 4021738219316640431L;

    private @SpringBean PreferencesService preferencesService;
    private @SpringBean UserDao userRepository;

    private final IModel<Project> project;
    private final IModel<Layout> layout;

    public SplitCurationLayoutToggle(String aId, IModel<Project> aProject)
    {
        super(aId);

        project = aProject;
        layout = LoadableDetachableModel.of(() -> loadState().getEffectiveLayout(loadPageType()));

        var toggle = new LambdaAjaxLink("toggle", this::actionToggle);
        // Shows what clicking switches to
        toggle.add(new WebMarkupContainer("icon").add(AttributeModifier.replace("class", layout
                .map(l -> l == Layout.COLUMNS ? "fas fa-grip-lines" : "fas fa-table-columns"))));
        toggle.add(new Label("label",
                layout.map(l -> getString(l == Layout.COLUMNS ? "stackedLabel" : "columnsLabel"))));
        toggle.add(AttributeModifier.replace("title",
                layout.map(l -> getString(l == Layout.COLUMNS ? "stacked" : "columns"))));
        add(toggle);
    }

    private SplitCurationEditorLayoutState loadState()
    {
        return preferencesService.loadTraitsForUserAndProject(
                KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE, userRepository.getCurrentUser(),
                project.getObject());
    }

    private CurationPageType loadPageType()
    {
        return preferencesService
                .loadDefaultTraitsForProject(KEY_CURATION_MANAGER_PREFS, project.getObject())
                .getCurationPageType();
    }

    private void actionToggle(AjaxRequestTarget aTarget)
    {
        var state = loadState();
        var current = state.getEffectiveLayout(loadPageType());
        state.setLayout(current == Layout.COLUMNS ? Layout.STACKED : Layout.COLUMNS);
        preferencesService.saveTraitsForUserAndProject(KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE,
                userRepository.getCurrentUser(), project.getObject(), state);

        // The layout decides the editor's whole component tree, so the page has to be rebuilt. A
        // plain reload would get the same stored page instance back (the URL carries the page
        // version), so drop the version and keep the fragment with the open document and position.
        aTarget.appendJavaScript("if (window.location.search) { window.location.href = "
                + "window.location.pathname + window.location.hash; } "
                + "else { window.location.reload(); }");
    }
}
