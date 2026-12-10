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
package de.tudarmstadt.ukp.clarin.webanno.ui.annotation.detail;

import static de.tudarmstadt.ukp.inception.rendering.vmodel.VID.NONE;
import static de.tudarmstadt.ukp.inception.support.lambda.LambdaBehavior.visibleWhen;
import static de.tudarmstadt.ukp.inception.support.uima.ICasUtil.selectAnnotationByAddr;
import static java.util.Comparator.comparingInt;
import static org.apache.uima.fit.util.CasUtil.select;
import static java.util.stream.Collectors.toSet;
import static org.apache.commons.lang3.StringUtils.abbreviate;
import static org.apache.commons.lang3.StringUtils.isEmpty;
import static org.apache.commons.lang3.StringUtils.normalizeSpace;

import java.io.IOException;
import java.io.Serializable;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import org.apache.uima.cas.CAS;
import org.apache.uima.cas.text.AnnotationFS;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxChannel;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.attributes.AjaxRequestAttributes;
import org.apache.wicket.ajax.attributes.CallbackParameter;
import org.apache.wicket.feedback.IFeedback;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.OnDomReadyHeaderItem;
import org.apache.wicket.markup.html.form.ChoiceRenderer;
import org.apache.wicket.markup.html.form.DropDownChoice;
import org.apache.wicket.markup.html.form.Form;
import org.apache.wicket.markup.html.form.ListChoice;
import org.apache.wicket.markup.html.panel.Panel;
import org.apache.wicket.model.IModel;
import org.apache.wicket.model.LoadableDetachableModel;
import org.apache.wicket.model.Model;
import org.apache.wicket.spring.injection.annot.SpringBean;
import org.apache.wicket.util.string.StringValue;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.env.Environment;

import de.tudarmstadt.ukp.clarin.webanno.model.AnnotationFeature;
import de.tudarmstadt.ukp.clarin.webanno.model.AnnotationLayer;
import de.tudarmstadt.ukp.inception.annotation.layer.relation.api.CreateRelationAnnotationRequest;
import de.tudarmstadt.ukp.inception.annotation.layer.relation.api.RelationAdapter;
import de.tudarmstadt.ukp.inception.annotation.layer.span.api.SpanLayerSupport;
import de.tudarmstadt.ukp.inception.rendering.Renderer;
import de.tudarmstadt.ukp.inception.rendering.editorstate.AnnotatorState;
import de.tudarmstadt.ukp.inception.rendering.vmodel.VID;
import de.tudarmstadt.ukp.inception.schema.api.AnnotationSchemaService;
import de.tudarmstadt.ukp.inception.rendering.editorstate.AnnotationException;
import de.tudarmstadt.ukp.clarin.webanno.api.annotation.exception.IllegalPlacementException;
import de.tudarmstadt.ukp.inception.schema.api.config.AnnotationSchemaProperties;
import de.tudarmstadt.ukp.inception.schema.api.feature.TypeUtil;
import de.tudarmstadt.ukp.inception.schema.api.layer.LayerSupportRegistry;
import de.tudarmstadt.ukp.inception.support.lambda.LambdaAjaxButton;
import de.tudarmstadt.ukp.inception.support.lambda.LambdaAjaxFormComponentUpdatingBehavior;
import de.tudarmstadt.ukp.inception.support.lambda.LambdaChoiceRenderer;
import de.tudarmstadt.ukp.inception.support.uima.WebAnnoCasUtil;

/**
 * Creates relations from/to the selected span without dragging: the other end is picked from a
 * filterable list of all spans in the document the relation layer can attach to. Moving through the
 * list (keyboard or mouse) scrolls the editor to the candidate and pings it.
 */
public class RelationPickerPanel
    extends Panel
{
    private static final long serialVersionUID = 4180470185458305915L;

    private static final Logger LOG = LoggerFactory.getLogger(RelationPickerPanel.class);

    /**
     * Comma-separated names of the span layers offered as the other end of a relation. Empty means
     * every layer the relation layer can attach to.
     */
    public static final String PROP_TARGET_LAYERS = "annotation.relation-picker.target-layers";

    private static final int MAX_TEXT_LENGTH = 50;
    private static final String CAS_TYPE_STRING = CAS.TYPE_NAME_STRING;

    private @SpringBean AnnotationSchemaService schemaService;
    private @SpringBean LayerSupportRegistry layerRegistry;
    private @SpringBean AnnotationSchemaProperties schemaProperties;
    private @SpringBean Environment environment;

    private final IModel<AnnotationLayer> relationLayer = Model.of();
    private final IModel<String> label = Model.of();
    private final IModel<Boolean> selectedIsOrigin = Model.of(false);
    private final IModel<Candidate> candidate = Model.of();

    private final IModel<List<AnnotationLayer>> relationLayers;
    private final IModel<List<Candidate>> candidates;

    private DropDownChoice<Boolean> direction;
    private final PreviewBehavior previewBehavior;

    public RelationPickerPanel(String aId, IModel<AnnotatorState> aModel)
    {
        super(aId, aModel);
        setOutputMarkupPlaceholderTag(true);

        relationLayers = LoadableDetachableModel.of(this::listRelationLayers);
        candidates = LoadableDetachableModel.of(this::listCandidates);

        add(visibleWhen(this::isApplicable));

        var form = new Form<Void>("form");
        add(form);

        var layerChoice = new DropDownChoice<>("relationLayer", relationLayer, relationLayers,
                new ChoiceRenderer<>("uiName"));
        layerChoice.add(visibleWhen(() -> relationLayers.getObject().size() > 1));
        layerChoice.add(new LambdaAjaxFormComponentUpdatingBehavior("change", _target -> {
            label.setObject(null);
            candidate.setObject(null);
            _target.add(this);
        }));
        form.add(layerChoice);

        var labelChoice = new DropDownChoice<>("label", label,
                LoadableDetachableModel.of(this::listLabels));
        labelChoice.setNullValid(true);
        labelChoice.add(visibleWhen(() -> labelFeature() != null));
        labelChoice.add(new LambdaAjaxFormComponentUpdatingBehavior("change", _target -> {
            guessDirection();
            _target.add(direction);
        }));
        form.add(labelChoice);

        direction = new DropDownChoice<>("direction", selectedIsOrigin, Arrays.asList(false, true),
                new LambdaChoiceRenderer<>(
                        origin -> origin ? "selected → picked" : "picked → selected"));
        direction.setOutputMarkupId(true);
        direction.add(new LambdaAjaxFormComponentUpdatingBehavior("change"));
        form.add(direction);

        var candidateList = new ListChoice<>("candidate", candidate, candidates,
                new ChoiceRenderer<Candidate>("display", "vid")
                {
                    private static final long serialVersionUID = 1L;

                    @Override
                    public Candidate getObject(String aId,
                            IModel<? extends List<? extends Candidate>> aChoices)
                    {
                        return aChoices.getObject().stream() //
                                .filter(c -> c.vid().equals(aId)) //
                                .findFirst().orElse(null);
                    }
                }, 8)
        {
            private static final long serialVersionUID = 1L;

            @Override
            protected CharSequence getDefaultChoice(String aSelectedValue)
            {
                // No "Choose One" entry - the list is navigated with the keyboard
                return "";
            }
        };
        candidateList.setOutputMarkupId(true);
        form.add(candidateList);

        form.add(new LambdaAjaxButton<>("add", (_target, _form) -> actionAdd(_target)));

        previewBehavior = new PreviewBehavior();
        add(previewBehavior);
    }

    public AnnotatorState getModelObject()
    {
        return (AnnotatorState) getDefaultModelObject();
    }

    private AnnotationDetailEditorPanel detailPanel()
    {
        return findParent(AnnotationDetailEditorPanel.class);
    }

    private boolean isApplicable()
    {
        var state = getModelObject();
        if (state == null || !state.getSelection().isSet()
                || state.getSelection().getAnnotation().getId() == NONE) {
            return false;
        }

        var layer = state.getSelectedAnnotationLayer();
        if (layer == null || !SpanLayerSupport.TYPE.equals(layer.getType())) {
            return false;
        }

        var adep = detailPanel();
        if (adep == null || adep.isFloating() || !adep.isDetailEditable()) {
            return false;
        }

        // With a restricted target set, the picker is for connecting other spans to those
        // targets (e.g. reactions to entities), not targets among themselves
        var allowed = allowedTargetLayerNames();
        if (!allowed.isEmpty() && allowed.contains(layer.getName())) {
            return false;
        }

        return !relationLayers.getObject().isEmpty();
    }

    @Override
    protected void onConfigure()
    {
        super.onConfigure();

        // Keep the chosen relation layer only while it can still attach to the selection
        var layers = relationLayers.getObject();
        if (!layers.contains(relationLayer.getObject())) {
            relationLayer.setObject(layers.isEmpty() ? null : layers.get(0));
            label.setObject(null);
        }

        // The candidate refers to the previous selection's document position - start fresh
        if (candidate.getObject() != null
                && !candidates.getObject().contains(candidate.getObject())) {
            candidate.setObject(null);
        }
    }

    private List<AnnotationLayer> listRelationLayers()
    {
        var state = getModelObject();
        if (state == null || state.getSelectedAnnotationLayer() == null
                || !SpanLayerSupport.TYPE.equals(state.getSelectedAnnotationLayer().getType())) {
            return Collections.emptyList();
        }

        return schemaService.getRelationLayersFor(state.getSelectedAnnotationLayer()).stream() //
                .filter(l -> !l.isReadonly()) //
                .toList();
    }

    /**
     * @return the feature the label dropdown sets: the first visible string feature with a tagset.
     */
    private AnnotationFeature labelFeature()
    {
        var layer = relationLayer.getObject();
        if (layer == null) {
            return null;
        }

        return schemaService.listEnabledFeatures(layer).stream() //
                .filter(f -> f.isVisible() && CAS_TYPE_STRING.equals(f.getType())
                        && f.getTagset() != null) //
                .findFirst().orElse(null);
    }

    private List<String> listLabels()
    {
        var feature = labelFeature();
        if (feature == null) {
            return Collections.emptyList();
        }

        return schemaService.listTags(feature.getTagset()).stream() //
                .map(t -> t.getName()) //
                .toList();
    }

    private AnnotationFS selectedFs(CAS aCas)
    {
        return selectAnnotationByAddr(aCas,
                getModelObject().getSelection().getAnnotation().getId());
    }

    private Set<String> allowedTargetLayerNames()
    {
        var value = environment.getProperty(PROP_TARGET_LAYERS, "");
        return Arrays.stream(value.split(",")) //
                .map(String::trim) //
                .filter(v -> !v.isEmpty()) //
                .collect(toSet());
    }

    private List<AnnotationLayer> targetLayers(AnnotationLayer aSelectedLayer)
    {
        var layer = relationLayer.getObject();
        if (layer == null) {
            return Collections.emptyList();
        }

        List<AnnotationLayer> layers;
        if (layer.getAttachType() != null) {
            layers = List.of(layer.getAttachType());
        }
        else if (!schemaProperties.isCrossLayerRelationsEnabled()) {
            layers = List.of(aSelectedLayer);
        }
        else {
            layers = schemaService.listEnabledLayers(aSelectedLayer.getProject()).stream() //
                    .filter(l -> SpanLayerSupport.TYPE.equals(l.getType())) //
                    .toList();
        }

        var allowed = allowedTargetLayerNames();
        if (allowed.isEmpty()) {
            return layers;
        }

        return layers.stream().filter(l -> allowed.contains(l.getName())).toList();
    }

    private List<Candidate> listCandidates()
    {
        if (relationLayer.getObject() == null || !isApplicableQuiet()) {
            return Collections.emptyList();
        }

        CAS cas;
        AnnotationFS selected;
        try {
            cas = detailPanel().detailCas();
            selected = selectedFs(cas);
        }
        catch (Exception e) {
            LOG.error("Unable to access editor CAS", e);
            return Collections.emptyList();
        }

        var sentenceBegins = WebAnnoCasUtil.selectSentences(cas).stream() //
                .mapToInt(AnnotationFS::getBegin) //
                .sorted().toArray();
        var selectedSentence = sentenceIndex(sentenceBegins, selected.getBegin());

        var linked = linkedEndpoints(cas, selected);

        var result = new ArrayList<Candidate>();
        for (var layer : targetLayers(getModelObject().getSelectedAnnotationLayer())) {
            var type = cas.getTypeSystem().getType(layer.getName());
            if (type == null) {
                continue;
            }

            var adapter = schemaService.getAdapter(layer);
            var features = schemaService.listSupportedFeatures(layer);
            Renderer renderer = layerRegistry.getLayerSupport(layer).createRenderer(layer,
                    () -> features);

            for (var fs : select(cas, type)) {
                if (fs.equals(selected)) {
                    continue;
                }

                var labelText = TypeUtil
                        .getUiLabelText(renderer.renderLabelFeatureValues(adapter, fs, features));
                var sentence = sentenceIndex(sentenceBegins, fs.getBegin());
                var vid = VID.of(fs);

                var display = new StringBuilder();
                if (linked.contains(vid)) {
                    display.append("✓ ");
                }
                display.append(abbreviate(normalizeSpace(fs.getCoveredText()), MAX_TEXT_LENGTH));
                display.append("  [").append(layer.getUiName());
                if (!isEmpty(labelText)) {
                    display.append(": ").append(abbreviate(labelText, MAX_TEXT_LENGTH));
                }
                display.append("]  S").append(sentence + 1);

                result.add(new Candidate(vid.toString(), fs.getBegin(), fs.getEnd(),
                        display.toString(), Math.abs(sentence - selectedSentence),
                        Math.abs(fs.getBegin() - selected.getBegin())));
            }
        }

        result.sort(comparingInt(Candidate::sentenceDistance) //
                .thenComparingInt(Candidate::offsetDistance));
        return result;
    }

    private boolean isApplicableQuiet()
    {
        var state = getModelObject();
        return state != null && state.getSelection().isSet()
                && state.getSelection().getAnnotation().getId() != NONE
                && state.getSelectedAnnotationLayer() != null
                && SpanLayerSupport.TYPE.equals(state.getSelectedAnnotationLayer().getType());
    }

    /**
     * @return the spans already connected to the selection via the chosen relation layer.
     */
    private Set<VID> linkedEndpoints(CAS aCas, AnnotationFS aSelected)
    {
        var result = new HashSet<VID>();
        for (var rel : schemaService.getAttachedRels(getModelObject().getSelectedAnnotationLayer(),
                aSelected)) {
            if (Objects.equals(rel.getLayer(), relationLayer.getObject())) {
                result.add(VID.of(rel.getEndpoint()));
            }
        }
        return result;
    }

    private static int sentenceIndex(int[] aSentenceBegins, int aOffset)
    {
        var idx = Arrays.binarySearch(aSentenceBegins, aOffset);
        return idx >= 0 ? idx : Math.max(0, -idx - 2);
    }

    /**
     * Picks the direction most often used with the chosen label in this document - e.g. a product
     * points from the reaction to the entity while a reactant points the other way.
     */
    private void guessDirection()
    {
        var layer = relationLayer.getObject();
        var feature = labelFeature();
        if (layer == null || feature == null || label.getObject() == null) {
            return;
        }

        try {
            var cas = detailPanel().detailCas();
            var type = cas.getTypeSystem().getType(layer.getName());
            var selectedType = selectedFs(cas).getType();
            var adapter = (RelationAdapter) schemaService.getAdapter(layer);
            var labelFeat = type.getFeatureByBaseName(feature.getName());

            int out = 0;
            int in = 0;
            for (var rel : select(cas, type)) {
                if (!label.getObject().equals(rel.getFeatureValueAsString(labelFeat))) {
                    continue;
                }
                var source = adapter.getSourceAnnotation(rel);
                var target = adapter.getTargetAnnotation(rel);
                if (source == null || target == null) {
                    continue;
                }
                var sourceIsSelectedType = source.getType().equals(selectedType);
                var targetIsSelectedType = target.getType().equals(selectedType);
                if (sourceIsSelectedType && !targetIsSelectedType) {
                    out++;
                }
                else if (targetIsSelectedType && !sourceIsSelectedType) {
                    in++;
                }
            }

            if (out != in) {
                selectedIsOrigin.setObject(out > in);
            }
        }
        catch (Exception e) {
            LOG.debug("Unable to guess relation direction", e);
        }
    }

    private void actionAdd(AjaxRequestTarget aTarget) throws IOException, AnnotationException
    {
        var adep = detailPanel();
        adep.ensureDetailIsEditable();

        var picked = candidate.getObject();
        if (picked == null) {
            error("Pick the other end of the relation from the list first.");
            aTarget.addChildren(getPage(), IFeedback.class);
            return;
        }

        var state = getModelObject();
        var layer = relationLayer.getObject();
        var cas = adep.detailCas();
        var selected = selectedFs(cas);
        var other = selectAnnotationByAddr(cas, VID.parse(picked.vid()).getId());

        var origin = selectedIsOrigin.getObject() ? selected : other;
        var target = selectedIsOrigin.getObject() ? other : selected;

        if (!schemaProperties.isCrossLayerRelationsEnabled()
                && !origin.getType().equals(target.getType())) {
            throw new IllegalPlacementException(
                    "Cannot create relation between spans on different layers");
        }

        var adapter = (RelationAdapter) schemaService.getAdapter(layer);
        var request = new CreateRelationAnnotationRequest(state.getDocument(),
                state.getUser().getUsername(), cas, origin, target);
        var rel = adapter.handle(request);

        var feature = labelFeature();
        try (var ctx = adapter.updateFeatureValues(state.getDocument(),
                state.getUser().getUsername(), rel)) {
            for (var f : adapter.listFeatures()) {
                if (f.equals(feature) && label.getObject() != null) {
                    ctx.setFeatureValue(f, label.getObject());
                }
                else if (f.isRemember()) {
                    ctx.setFeatureValue(f, state.getRememberedArcFeatures().get(f));
                }
            }
        }

        adep.detailActionHandler().writeEditorCas();

        candidate.setObject(null);

        // The selection stays on the span so the next participant can be added right away
        adep.refreshActiveEditor(aTarget);
        adep.refresh(aTarget);
        aTarget.appendJavaScript("RelationPicker.focusFilter('" + getMarkupId() + "');");
    }

    private void actionPreview(AjaxRequestTarget aTarget, String aVid)
    {
        // Resolve the one previewed span directly instead of rebuilding the whole candidate list
        // - previews fire repeatedly while moving through the list. It only scrolls, so a stale or
        // bogus id from the client is simply ignored.
        try {
            var vid = VID.parse(aVid);
            if (vid.isSynthetic() || vid.getId() == NONE) {
                return;
            }

            var fs = selectAnnotationByAddr(detailPanel().detailCas(), vid.getId());
            detailPanel().detailActionHandler().actionJump(aTarget, fs.getBegin(), fs.getEnd());
        }
        catch (Exception e) {
            LOG.debug("Unable to preview relation candidate [{}]", aVid, e);
        }
    }

    @Override
    public void renderHead(IHeaderResponse aResponse)
    {
        super.renderHead(aResponse);

        aResponse.render(OnDomReadyHeaderItem.forScript(RELATION_PICKER_JS + "RelationPicker.init('"
                + getMarkupId() + "', "
                + previewBehavior.getCallbackFunction(CallbackParameter.explicit("vid")) + ");"));
    }

    private class PreviewBehavior
        extends AbstractDefaultAjaxBehavior
    {
        private static final long serialVersionUID = -2215433436404154376L;

        @Override
        protected void updateAjaxAttributes(AjaxRequestAttributes aAttributes)
        {
            super.updateAjaxAttributes(aAttributes);
            // Only the most recent preview matters while moving quickly through the list
            aAttributes.setChannel(new AjaxChannel("relation-preview", AjaxChannel.Type.DROP));
        }

        @Override
        protected void respond(AjaxRequestTarget aTarget)
        {
            StringValue vid = getRequest().getRequestParameters().getParameterValue("vid");
            if (!vid.isEmpty()) {
                actionPreview(aTarget, vid.toString());
            }
        }
    }

    record Candidate(String vid, int begin, int end, String display, int sentenceDistance,
            int offsetDistance)
        implements Serializable
    {
        // Property-style accessors for Wicket's ChoiceRenderer
        public String getDisplay()
        {
            return display;
        }

        public String getVid()
        {
            return vid;
        }
    }

    // Client side: filter the list as you type, preview on focus/hover, Enter adds.
    private static final String RELATION_PICKER_JS = """
            window.RelationPicker = window.RelationPicker || {
              init: function(id, preview) {
                var root = document.getElementById(id);
                if (!root || root.dataset.rpInit) return;
                root.dataset.rpInit = '1';
                var filter = root.querySelector('.rp-filter');
                var list = root.querySelector('.rp-list');
                var add = root.querySelector('.rp-add');
                if (!filter || !list || !add) return;
                var timer = null, last = null;
                var schedule = function(vid) {
                  if (!vid || vid === last) return;
                  clearTimeout(timer);
                  timer = setTimeout(function() { last = vid; preview(vid); }, 250);
                };
                var visible = function() {
                  return Array.prototype.filter.call(list.options, function(o) { return !o.hidden; });
                };
                filter.addEventListener('input', function() {
                  var terms = filter.value.toLowerCase().split(/\\s+/).filter(Boolean);
                  Array.prototype.forEach.call(list.options, function(o) {
                    var t = o.text.toLowerCase();
                    o.hidden = !terms.every(function(term) { return t.indexOf(term) >= 0; });
                  });
                  if (list.selectedOptions.length && list.selectedOptions[0].hidden) list.selectedIndex = -1;
                });
                filter.addEventListener('keydown', function(e) {
                  if (e.key === 'ArrowDown' || e.key === 'Enter') {
                    e.preventDefault();
                    var v = visible();
                    if (!v.length) return;
                    if (e.key === 'Enter' && v.length === 1) { v[0].selected = true; add.click(); return; }
                    v[0].selected = true;
                    list.focus();
                    schedule(v[0].value);
                  }
                  else if (e.key === 'Escape') { filter.value = ''; filter.dispatchEvent(new Event('input')); }
                });
                list.addEventListener('change', function() { schedule(list.value); });
                list.addEventListener('keydown', function(e) {
                  if (e.key === 'Enter') { e.preventDefault(); if (list.value) add.click(); }
                  else if (e.key === 'ArrowUp' && visible()[0] && visible()[0].selected) {
                    e.preventDefault(); filter.focus();
                  }
                });
                list.addEventListener('mouseover', function(e) {
                  if (e.target && e.target.tagName === 'OPTION') schedule(e.target.value);
                });
              },
              focusFilter: function(id) {
                // Deferred: Wicket restores the previously focused element after the update
                setTimeout(function() {
                  var root = document.getElementById(id);
                  var filter = root && root.querySelector('.rp-filter');
                  if (filter) filter.focus();
                }, 150);
              }
            };
            """;
}
