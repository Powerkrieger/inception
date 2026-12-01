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
import static de.tudarmstadt.ukp.inception.support.lambda.LambdaBehavior.visibleWhen;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.EDITOR_SIZE_MAX;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.EDITOR_SIZE_MIN;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE;

import java.util.LinkedList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.function.BiConsumer;

import org.apache.wicket.AttributeModifier;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.event.IEvent;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.JavaScriptHeaderItem;
import org.apache.wicket.markup.head.OnDomReadyHeaderItem;
import org.apache.wicket.markup.html.form.ChoiceRenderer;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.panel.Fragment;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.LoadableDetachableModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.model.util.ListModel;
import org.apache.wicket.spring.injection.annot.SpringBean;
import org.wicketstuff.jquery.core.Options;

import de.tudarmstadt.ukp.clarin.webanno.api.casstorage.CasProvider;
import de.tudarmstadt.ukp.clarin.webanno.brat.annotation.BratLineOrientedAnnotationEditorFactory;
import de.tudarmstadt.ukp.clarin.webanno.brat.annotation.BratSentenceOrientedAnnotationEditorFactory;
import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.clarin.webanno.ui.curation.component.AnnotatorsPanel;
import de.tudarmstadt.ukp.clarin.webanno.ui.curation.component.AnnotatorsPanel.AnnotatorChoice;
import de.tudarmstadt.ukp.clarin.webanno.ui.curation.component.model.AnnotatorSegmentState;
import de.tudarmstadt.ukp.inception.curation.settings.CurationPageType;
import de.tudarmstadt.ukp.inception.editor.AnnotationEditorBase;
import de.tudarmstadt.ukp.inception.editor.AnnotationEditorRegistry;
import de.tudarmstadt.ukp.inception.editor.ContextMenuLookup;
import de.tudarmstadt.ukp.inception.preferences.PreferencesService;
import de.tudarmstadt.ukp.inception.rendering.editorstate.AnnotationActionHandler;
import de.tudarmstadt.ukp.inception.rendering.editorstate.AnnotatorState;
import de.tudarmstadt.ukp.inception.rendering.editorstate.DocumentEditorManager;
import de.tudarmstadt.ukp.inception.rendering.selection.EditorContentReplacedEvent;
import de.tudarmstadt.ukp.inception.schema.api.AnnotationSchemaService;
import de.tudarmstadt.ukp.inception.support.kendo.AjaxSplitterBehavior;
import de.tudarmstadt.ukp.inception.support.lambda.LambdaAjaxFormComponentUpdatingBehavior;
import de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.Layout;

/**
 * The curator's editor together with the annotators' read-only panes. Two layouts, chosen per user
 * and project (see {@link SplitCurationEditorLayoutState}):
 * <ul>
 * <li>{@link Layout#STACKED STACKED}: the curator's editor on top, one pane per annotator
 * below.</li>
 * <li>{@link Layout#COLUMNS COLUMNS}: like a merge tool - an annotator on the left, the curator's
 * editor in the middle, another annotator on the right. Each outer column has a selector for the
 * annotator it shows.</li>
 * </ul>
 */
public class SplitCurationEditor
    extends AnnotationEditorBase
{
    private static final long serialVersionUID = -6528200507315665141L;

    private static final String MID_SPLITTER = "splitter";
    private static final String MID_EDITOR = "editor";
    private static final String MID_ANNOTATORS_PANEL = "annotatorsPanel";
    private static final String MID_LEFT_PANEL = "leftPanel";
    private static final String MID_RIGHT_PANEL = "rightPanel";
    private static final String MID_LEFT_ANNOTATOR = "leftAnnotator";
    private static final String MID_RIGHT_ANNOTATOR = "rightAnnotator";

    private static final String FRAGMENT_STACKED = "stacked";
    private static final String FRAGMENT_COLUMNS = "columns";

    private static final int COLUMN_SIZE_DEFAULT = 30;
    private static final int COLUMN_SIZE_MIN = 10;

    /** Assigned to a column that has no annotator left to show - matches no user. */
    private static final String NOBODY = "";

    private @SpringBean AnnotationEditorRegistry editorRegistry;
    private @SpringBean AnnotationSchemaService annotationService;
    private @SpringBean PreferencesService preferencesService;
    private @SpringBean UserDao userRepository;

    private final Layout layout;
    private final Fragment splitter;
    private final AjaxSplitterBehavior splitterBehavior;
    private final AnnotationEditorBase innerEditor;
    private final List<AnnotatorsPanel> annotatorsPanels = new LinkedList<>();

    private final IModel<String> leftAnnotator = Model.of((String) null);
    private final IModel<String> rightAnnotator = Model.of((String) null);

    public SplitCurationEditor(String aId, IModel<AnnotatorState> aModel,
            DocumentEditorManager aManager, AnnotationActionHandler aActionHandler,
            CasProvider aCasProvider)
    {
        super(aId, aModel, aManager, aActionHandler, aCasProvider);

        layout = loadLayoutState().getEffectiveLayout(loadCurationPageType());

        splitter = new Fragment(MID_SPLITTER,
                layout == Layout.COLUMNS ? FRAGMENT_COLUMNS : FRAGMENT_STACKED, this);
        splitter.setOutputMarkupId(true);
        if (layout == Layout.COLUMNS) {
            splitter.add(AttributeModifier.append("class", "i7n-curation-columns"));
        }
        add(splitter);

        innerEditor = createInnerEditor(MID_EDITOR);
        splitter.add(innerEditor);

        if (layout == Layout.COLUMNS) {
            var left = createAnnotatorsPanel(MID_LEFT_PANEL, leftAnnotator);
            var right = createAnnotatorsPanel(MID_RIGHT_PANEL, rightAnnotator);
            splitter.add(left, right);
            splitter.add(createAnnotatorSelector(MID_LEFT_ANNOTATOR, leftAnnotator, left,
                    SplitCurationEditorLayoutState::setLeftAnnotator));
            splitter.add(createAnnotatorSelector(MID_RIGHT_ANNOTATOR, rightAnnotator, right,
                    SplitCurationEditorLayoutState::setRightAnnotator));
        }
        else {
            splitter.add(createAnnotatorsPanel(MID_ANNOTATORS_PANEL, null));
        }

        splitterBehavior = createSplitterBehavior();
        splitter.add(splitterBehavior);
    }

    private AnnotatorsPanel createAnnotatorsPanel(String aId, IModel<String> aShownAnnotator)
    {
        var segments = new LinkedList<AnnotatorSegmentState>();
        var segment = new AnnotatorSegmentState();
        segment.setAnnotatorState(getModelObject());
        segments.add(segment);

        var panel = new AnnotatorsPanel(aId, getDocumentEditorManager(), new ListModel<>(segments));
        panel.setSelectAnnotationOnMerge(true);
        panel.setShowDetailsEnabled(true);
        panel.setShownAnnotator(aShownAnnotator);
        panel.setOutputMarkupPlaceholderTag(true);
        panel.add(visibleWhen(getModel().map(AnnotatorState::getDocument).isPresent()));
        annotatorsPanels.add(panel);
        return panel;
    }

    private DropDownChoice<String> createAnnotatorSelector(String aId, IModel<String> aModel,
            AnnotatorsPanel aPanel, BiConsumer<SplitCurationEditorLayoutState, String> aPersist)
    {
        var choices = LoadableDetachableModel
                .of(() -> annotatorsPanels.get(0).listAnnotatorChoices(getModelObject()));

        var selector = new DropDownChoice<String>(aId, aModel,
                choices.map(list -> list.stream().map(AnnotatorChoice::username).toList()),
                new ChoiceRenderer<String>()
                {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public Object getDisplayValue(String aUsername)
                    {
                        return choices.getObject().stream() //
                                .filter(c -> c.username().equals(aUsername)) //
                                .map(AnnotatorChoice::label) //
                                .findFirst().orElse(aUsername);
                    }

                    @Override
                    public String getIdValue(String aUsername, int aIndex)
                    {
                        return aUsername;
                    }
                });
        selector.setNullValid(false);
        selector.setOutputMarkupId(true);
        selector.add(visibleWhen(getModel().map(AnnotatorState::getDocument).isPresent()));
        selector.add(new LambdaAjaxFormComponentUpdatingBehavior("change", _target -> {
            var state = loadLayoutState();
            aPersist.accept(state, aModel.getObject());
            saveLayoutState(state);
            try {
                aPanel.init(_target, getModelObject());
            }
            catch (Exception e) {
                handleError("Unable to load the annotator's document", e);
            }
        }));
        return selector;
    }

    /**
     * Pick the annotators for the two columns: the remembered ones if they are still available,
     * otherwise the first two available. Never shows the same annotator twice unless there is only
     * one.
     */
    private void resolveColumnAnnotators()
    {
        var available = annotatorsPanels.get(0).listAnnotatorChoices(getModelObject()).stream() //
                .map(AnnotatorChoice::username) //
                .toList();
        var state = loadLayoutState();

        var left = available.contains(state.getLeftAnnotator()) ? state.getLeftAnnotator()
                : available.stream().findFirst().orElse(NOBODY);

        var right = available.contains(state.getRightAnnotator())
                && !Objects.equals(state.getRightAnnotator(), left) ? state.getRightAnnotator()
                        : available.stream().filter(u -> !u.equals(left)).findFirst()
                                .orElse(NOBODY);

        leftAnnotator.setObject(left);
        rightAnnotator.setObject(right);
    }

    private AjaxSplitterBehavior createSplitterBehavior()
    {
        var orientation = layout == Layout.COLUMNS ? AjaxSplitterBehavior.Orientation.HORIZONTAL
                : AjaxSplitterBehavior.Orientation.VERTICAL;

        return new AjaxSplitterBehavior("#" + splitter.getMarkupId(), orientation, new Options())
        {
            private static final long serialVersionUID = 1L;

            @Override
            public void renderHead(org.apache.wicket.Component aComponent,
                    IHeaderResponse aResponse)
            {
                // This splitter is delivered by an Ajax response into a container that is still
                // being laid out, so the client must not try to infer the sizes from the widget -
                // declaring the panes here also declares the percentages to restore.
                if (layout == Layout.COLUMNS) {
                    var column = new Options("size", Options.asString(COLUMN_SIZE_DEFAULT + "%")) //
                            .set("min", Options.asString(COLUMN_SIZE_MIN + "%"));
                    setPanes(column, new Options(), column);
                }
                else {
                    setPanes(new Options("size", Options.asString(loadEditorSize() + "%")) //
                            .set("min", Options.asString(EDITOR_SIZE_MIN + "%")) //
                            .set("max", Options.asString(EDITOR_SIZE_MAX + "%")), new Options());
                }
                super.renderHead(aComponent, aResponse);
            }

            @Override
            protected void onResize(AjaxRequestTarget aTarget, double[] aSizes)
            {
                if (layout == Layout.STACKED && aSizes.length >= 1) {
                    persistEditorSize(aSizes[0]);
                }
            }
        };
    }

    private CurationPageType loadCurationPageType()
    {
        var project = getModelObject().getProject();
        if (project == null) {
            return null;
        }

        return preferencesService.loadDefaultTraitsForProject(KEY_CURATION_MANAGER_PREFS, project)
                .getCurationPageType();
    }

    private SplitCurationEditorLayoutState loadLayoutState()
    {
        var project = getModelObject().getProject();
        if (project == null) {
            return new SplitCurationEditorLayoutState();
        }

        return preferencesService.loadTraitsForUserAndProject(
                KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE, userRepository.getCurrentUser(), project);
    }

    private void saveLayoutState(SplitCurationEditorLayoutState aState)
    {
        var project = getModelObject().getProject();
        if (project == null) {
            return;
        }

        preferencesService.saveTraitsForUserAndProject(KEY_SPLIT_CURATION_EDITOR_LAYOUT_STATE,
                userRepository.getCurrentUser(), project, aState);
    }

    private double loadEditorSize()
    {
        return loadLayoutState().getEditorSize();
    }

    private void persistEditorSize(double aSize)
    {
        var layoutState = loadLayoutState();
        layoutState.setEditorSize(aSize);
        saveLayoutState(layoutState);
    }

    private AnnotationEditorBase createInnerEditor(String aId)
    {
        var state = getModelObject();

        var editorId = annotationService.isSentenceLayerEditable(state.getProject())
                ? BratLineOrientedAnnotationEditorFactory.ID
                : BratSentenceOrientedAnnotationEditorFactory.ID;

        var factory = editorRegistry.getEditorFactory(editorId);
        if (factory == null) {
            if (state.getDocument() != null) {
                factory = editorRegistry.getPreferredEditorFactory(state.getProject(),
                        state.getDocument().getFormat());
            }
            else {
                factory = editorRegistry.getDefaultEditorFactory();
            }
        }

        state.setEditorFactoryId(factory.getBeanName());

        var editor = factory.create(aId, getModel(), getDocumentEditorManager(), getActionHandler(),
                getCasProvider());
        editor.add(visibleWhen(getModel().map(AnnotatorState::getDocument).isPresent()));
        editor.setOutputMarkupPlaceholderTag(true);

        // Establish the paging strategy of the editor that actually shows the text. The outer
        // factory's initState deliberately does nothing, so this is the only place it is set.
        factory.initState(state);

        return editor;
    }

    @Override
    public void renderHead(IHeaderResponse aResponse)
    {
        super.renderHead(aResponse);

        if (layout == Layout.COLUMNS) {
            aResponse.render(JavaScriptHeaderItem
                    .forReference(SplitCurationColumnsJavaScriptReference.get()));
            aResponse.render(OnDomReadyHeaderItem
                    .forScript("SplitCurationColumns.init('" + splitter.getMarkupId() + "');"));
        }
    }

    @Override
    public void onEvent(IEvent<?> aEvent)
    {
        // We do not use @OnEvent here because it skips invisible components

        super.onEvent(aEvent);

        if (!(aEvent.getPayload() instanceof EditorContentReplacedEvent event)) {
            return;
        }

        // The event is broadcast across the whole page, so ignore the ones belonging to another
        // editor's state (e.g. a reference-document sidebar viewer).
        if (event.getSource() != getModelObject()) {
            return;
        }

        try {
            if (layout == Layout.COLUMNS) {
                // Another document may come with other annotators
                resolveColumnAnnotators();
                event.getRequestHandler().add(splitter.get(MID_LEFT_ANNOTATOR),
                        splitter.get(MID_RIGHT_ANNOTATOR));
            }

            for (var panel : annotatorsPanels) {
                panel.init(event.getRequestHandler(), getModelObject());
            }
        }
        catch (Exception e) {
            handleError("Unable to load the annotator's documents", e);
        }
    }

    @Override
    public void requestRender(AjaxRequestTarget aTarget)
    {
        if (aTarget == null) {
            return;
        }

        innerEditor.requestRender(aTarget);
        for (var panel : annotatorsPanels) {
            panel.requestRender(aTarget, getModelObject());
        }
    }

    @Override
    protected void render(AjaxRequestTarget aTarget)
    {
        // Nothing to do - requestRender delegates to the parts, which render themselves.
    }

    @Override
    protected void onRemove()
    {
        getRequestCycle().find(AjaxRequestTarget.class).ifPresent(splitterBehavior::destroy);

        super.onRemove();
    }

    @Override
    public Optional<ContextMenuLookup> getContextMenuLookup()
    {
        // The curator's editor is where annotations are edited, so its context menu is the one the
        // editor actions expect to open. The annotators panels drive their own context menus
        // directly and do not go through this lookup.
        return innerEditor.getContextMenuLookup();
    }
}
