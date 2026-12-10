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

import static java.lang.String.format;

import org.apache.wicket.Component;
import org.apache.wicket.ajax.AbstractDefaultAjaxBehavior;
import org.apache.wicket.ajax.AjaxRequestTarget;
import org.apache.wicket.ajax.attributes.AjaxRequestAttributes;
import org.apache.wicket.ajax.attributes.AjaxRequestAttributes.Method;
import org.apache.wicket.ajax.AjaxChannel;
import org.apache.wicket.injection.Injector;
import org.apache.wicket.markup.head.IHeaderResponse;
import org.apache.wicket.markup.head.OnDomReadyHeaderItem;
import org.apache.wicket.spring.injection.annot.SpringBean;

import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.inception.support.spring.ApplicationEventPublisherHolder;

/**
 * Sends a background request every {@link UserActivityHeartbeatProperties#getInterval()} while the
 * page is visible and the user produced input within
 * {@link UserActivityHeartbeatProperties#getIdleThreshold()}. Each request publishes a
 * {@link UserActivityEvent}.
 */
public class UserActivityHeartbeatBehavior
    extends AbstractDefaultAjaxBehavior
{
    private static final long serialVersionUID = -6391872304413358723L;

    /** Ajax channel used by the heartbeat; the busy indicator ignores requests on it. */
    public static final String CHANNEL = "activity-heartbeat";

    private @SpringBean UserDao userService;
    private @SpringBean ApplicationEventPublisherHolder eventPublisher;
    private @SpringBean UserActivityHeartbeatProperties properties;

    public UserActivityHeartbeatBehavior()
    {
        Injector.get().inject(this);
    }

    @Override
    public boolean isEnabled(Component aComponent)
    {
        return properties.isEnabled() && userService.getCurrentUsername() != null;
    }

    @Override
    protected void updateAjaxAttributes(AjaxRequestAttributes aAttributes)
    {
        super.updateAjaxAttributes(aAttributes);
        aAttributes.setMethod(Method.POST);
        // Never queue behind (or block) the user's own requests
        aAttributes.setChannel(new AjaxChannel(CHANNEL, AjaxChannel.Type.DROP));
    }

    @Override
    public void renderHead(Component aComponent, IHeaderResponse aResponse)
    {
        super.renderHead(aComponent, aResponse);

        var script = String.join("\n", //
                "(function() {", //
                "  var a = window.inceptionActivity;", //
                "  if (a && a.timer) { clearInterval(a.timer); }", //
                "  if (!a) {", //
                "    a = window.inceptionActivity = { last: Date.now() };", //
                "    a.mark = function() { a.last = Date.now(); };", //
                "    a.types = ['mousemove', 'mousedown', 'keydown', 'wheel', 'scroll', "
                        + "'touchstart'];", //
                "    a.watch = function(doc) {", //
                "      if (!doc || doc.inceptionActivityWatched) { return; }", //
                "      doc.inceptionActivityWatched = true;", //
                "      a.types.forEach(function(t) {", //
                "        doc.addEventListener(t, a.mark, { capture: true, passive: true });", //
                "      });", //
                "    };", //
                "    a.watch(document);", //
                "    document.addEventListener('visibilitychange', function() {", //
                "      if (document.visibilityState === 'visible') { a.mark(); }", //
                "    });", //
                "  }", //
                "  a.timer = setInterval(function() {", //
                "    // Editors may render into same-origin iframes whose events do not bubble", //
                "    document.querySelectorAll('iframe').forEach(function(f) {", //
                "      try { a.watch(f.contentDocument); } catch (e) { /* cross-origin */ }", //
                "    });", //
                format("    if (document.visibilityState === 'visible' && Date.now() - a.last < %d) {",
                        properties.getIdleThreshold().toMillis()), //
                "      " + getCallbackScript(), //
                "    }", //
                format("  }, %d);", properties.getInterval().toMillis()), //
                "})();");

        aResponse.render(OnDomReadyHeaderItem.forScript(script));
    }

    @Override
    protected void respond(AjaxRequestTarget aTarget)
    {
        var sessionOwner = userService.getCurrentUsername();
        if (sessionOwner == null) {
            return;
        }

        var page = getComponent().getPage();
        var event = new UserActivityEvent(this, sessionOwner, null, null, null,
                page.getClass().getSimpleName());
        if (page instanceof UserActivityContributor contributor) {
            event = contributor.contributeUserActivity(event);
        }

        eventPublisher.get().publishEvent(event);
    }
}
