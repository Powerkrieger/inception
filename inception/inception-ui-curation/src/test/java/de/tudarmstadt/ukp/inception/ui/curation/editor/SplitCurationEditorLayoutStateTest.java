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

import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.EDITOR_SIZE_DEFAULT;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.EDITOR_SIZE_MAX;
import static de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.EDITOR_SIZE_MIN;
import static de.tudarmstadt.ukp.inception.support.json.JSONUtil.fromJsonString;
import static de.tudarmstadt.ukp.inception.support.json.JSONUtil.toJsonString;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

import de.tudarmstadt.ukp.inception.curation.settings.CurationPageType;
import de.tudarmstadt.ukp.inception.ui.curation.editor.SplitCurationEditorLayoutState.Layout;

class SplitCurationEditorLayoutStateTest
{
    @Test
    void thatTheEditorSizeDefaultsWhenNeverSet()
    {
        assertThat(new SplitCurationEditorLayoutState().getEditorSize())
                .isEqualTo(EDITOR_SIZE_DEFAULT);
    }

    @Test
    void thatAnEditorSizeInRangeIsKept()
    {
        var sut = new SplitCurationEditorLayoutState();
        sut.setEditorSize(72.5);
        assertThat(sut.getEditorSize()).isEqualTo(72.5);
    }

    /**
     * Dragging the splitter to an extreme reports a size slightly past the bound because of
     * splitbar-width rounding. Those have to be clamped and stored, not rejected - rejecting them
     * would make the pane snap back to its previous size on the next page load.
     */
    @Test
    void thatOutOfRangeEditorSizesAreClampedRatherThanDropped()
    {
        var sut = new SplitCurationEditorLayoutState();

        sut.setEditorSize(EDITOR_SIZE_MAX + 3.0);
        assertThat(sut.getEditorSize()).isEqualTo(EDITOR_SIZE_MAX);

        sut.setEditorSize(EDITOR_SIZE_MIN - 3.0);
        assertThat(sut.getEditorSize()).isEqualTo(EDITOR_SIZE_MIN);
    }

    /**
     * This is a two-pane vertical splitter, so it must not inherit the annotation page's sidebar
     * cap of roughly a third - that exists only because two sidebars plus a center area have to
     * fit.
     */
    @Test
    void thatTheEditorMayTakeMostOfTheHeight()
    {
        var sut = new SplitCurationEditorLayoutState();
        sut.setEditorSize(80.0);
        assertThat(sut.getEditorSize()).isEqualTo(80.0);
    }

    /**
     * A curator who never chose a layout follows the project's curation page type - also when their
     * stored preferences predate the layout setting (they only carry the editor size).
     */
    @Test
    void thatTheLayoutFollowsTheProjectUntilChosen() throws Exception
    {
        assertThat(new SplitCurationEditorLayoutState().getLayout()).isNull();

        var stored = fromJsonString(SplitCurationEditorLayoutState.class, "{\"editorSize\":60.0}");
        assertThat(stored.getLayout()).isNull();
        assertThat(stored.getEffectiveLayout(CurationPageType.THREE_COLUMNS))
                .isEqualTo(Layout.COLUMNS);
        assertThat(stored.getEffectiveLayout(CurationPageType.WEBANNO)).isEqualTo(Layout.STACKED);
        assertThat(stored.getEffectiveLayout(null)).isEqualTo(Layout.STACKED);
        assertThat(stored.getEditorSize()).isEqualTo(60.0);
        assertThat(stored.getLeftAnnotator()).isNull();
        assertThat(stored.getRightAnnotator()).isNull();
    }

    @Test
    void thatAChosenStackedLayoutIsKept() throws Exception
    {
        var sut = new SplitCurationEditorLayoutState();
        sut.setLayout(Layout.STACKED);

        var restored = fromJsonString(SplitCurationEditorLayoutState.class, toJsonString(sut));

        assertThat(restored.getLayout()).isEqualTo(Layout.STACKED);
        // The curator's own choice wins over the project's page type
        assertThat(restored.getEffectiveLayout(CurationPageType.THREE_COLUMNS))
                .isEqualTo(Layout.STACKED);
    }

    @Test
    void thatTheColumnLayoutAndItsAnnotatorsSurviveStorage() throws Exception
    {
        var sut = new SplitCurationEditorLayoutState();
        sut.setLayout(Layout.COLUMNS);
        sut.setLeftAnnotator("alice");
        sut.setRightAnnotator("bob");

        var restored = fromJsonString(SplitCurationEditorLayoutState.class, toJsonString(sut));

        assertThat(restored.getLayout()).isEqualTo(Layout.COLUMNS);
        assertThat(restored.getLeftAnnotator()).isEqualTo("alice");
        assertThat(restored.getRightAnnotator()).isEqualTo("bob");
    }
}
