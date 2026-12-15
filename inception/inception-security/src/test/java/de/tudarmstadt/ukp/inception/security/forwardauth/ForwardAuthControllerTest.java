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
package de.tudarmstadt.ukp.inception.security.forwardauth;

import static de.tudarmstadt.ukp.inception.security.forwardauth.ForwardAuthController.HEADER_USER;
import static java.util.Arrays.asList;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;
import static org.springframework.http.HttpHeaders.LOCATION;
import static org.springframework.http.HttpStatus.FOUND;
import static org.springframework.http.HttpStatus.NO_CONTENT;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.clarin.webanno.security.model.User;
import jakarta.servlet.http.HttpServletRequest;

@ExtendWith(MockitoExtension.class)
class ForwardAuthControllerTest
{
    private @Mock UserDao userService;
    private @Mock HttpServletRequest request;

    private ForwardAuthPropertiesImpl properties;
    private ForwardAuthController sut;

    @BeforeEach
    void setup()
    {
        properties = new ForwardAuthPropertiesImpl();
        properties.setReturnPaths(asList("/viewer/", "/tools/chooser"));
        sut = new ForwardAuthController(userService, properties);
    }

    @Test
    void thatUsernameIsReturned()
    {
        when(userService.getSessionOwner()).thenReturn(user("anna.b", true));

        var response = sut.whoami();

        assertThat(response.getStatusCode()).isEqualTo(NO_CONTENT);
        assertThat(response.getHeaders().getFirst(HEADER_USER)).isEqualTo("anna.b");
    }

    @Test
    void thatUsernameIsEncoded()
    {
        when(userService.getSessionOwner()).thenReturn(user("jürgen@example", true));

        assertThat(sut.whoami().getHeaders().getFirst(HEADER_USER))
                .isEqualTo("j%C3%BCrgen%40example");
    }

    @Test
    void thatDisabledUserIsRefused()
    {
        when(userService.getSessionOwner()).thenReturn(user("anna", false));

        assertThat(sut.whoami().getStatusCode()).isEqualTo(UNAUTHORIZED);
        assertThat(sut.whoami().getHeaders().getFirst(HEADER_USER)).isNull();
    }

    @Test
    void thatDeletedUserIsRefused()
    {
        when(userService.getSessionOwner()).thenReturn(null);

        assertThat(sut.whoami().getStatusCode()).isEqualTo(UNAUTHORIZED);
    }

    @ParameterizedTest
    @ValueSource(strings = { "/viewer", "/viewer/", "/viewer/a/b.html?x=1&y=//z#top",
            "/tools/chooser", "/tools/chooser/list" })
    void thatConfiguredPathsAreAccepted(String aUrl)
    {
        var response = sut.login(aUrl, request);

        assertThat(response.getStatusCode()).isEqualTo(FOUND);
        assertThat(response.getHeaders().getFirst(LOCATION)).isEqualTo(aUrl);
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = { "", "/", "viewer/", "/other", "/viewer-evil", "/tools",
            "https://evil.example/viewer/", "//evil.example/viewer/", "/\\evil.example",
            "/viewer/\\evil.example", "/viewer//evil.example", "/viewer/../admin", "/viewer/..",
            "/viewer/./x", "/viewer/%2e%2e/admin", "/viewer/%2F..", "/viewer/%252e%252e/admin",
            "/viewer/a b", "/viewer/\r\nX-Evil: 1", "/\t/evil.example", "javascript:alert(1)" })
    void thatOtherAddressesLeadToTheApplication(String aUrl)
    {
        when(request.getContextPath()).thenReturn("/inception");

        var response = sut.login(aUrl, request);

        assertThat(response.getStatusCode()).isEqualTo(FOUND);
        assertThat(response.getHeaders().getFirst(LOCATION)).isEqualTo("/inception/");
    }

    @Test
    void thatNothingIsAcceptedByDefault()
    {
        sut = new ForwardAuthController(userService, new ForwardAuthPropertiesImpl());

        assertThat(sut.isAllowedReturnUrl("/viewer/")).isFalse();
    }

    private static User user(String aName, boolean aEnabled)
    {
        var user = new User(aName);
        user.setEnabled(aEnabled);
        return user;
    }
}
