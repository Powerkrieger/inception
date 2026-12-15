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

import static de.tudarmstadt.ukp.inception.security.config.InceptionSecurityWebUIApiAutoConfiguration.BASE_API_URL;
import static de.tudarmstadt.ukp.inception.security.config.InceptionSecurityWebUIApiAutoConfiguration.BASE_URL;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.apache.commons.lang3.StringUtils.stripEnd;
import static org.springframework.http.HttpHeaders.LOCATION;
import static org.springframework.http.HttpStatus.FOUND;
import static org.springframework.http.HttpStatus.SEE_OTHER;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;

import java.util.regex.Pattern;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.logout.SecurityContextLogoutHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.util.UriUtils;

import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

/**
 * Lets other web applications behind the same reverse proxy reuse the login of this application.
 */
@RestController
public class ForwardAuthController
{
    public static final String FORWARD_AUTH_API_URL = BASE_API_URL + "/forward-auth";
    public static final String WHOAMI_URL = FORWARD_AUTH_API_URL + "/whoami";
    public static final String LOGIN_URL = BASE_URL + "/forward-auth/login";

    public static final String LOGOUT_URL = BASE_URL + "/forward-auth/logout";

    public static final String HEADER_USER = "X-Inception-User";
    public static final String PARAM_RETURN = "return";

    // Anything which browsers, proxies or servers might interpret differently than we do: empty
    // path segments (a leading one would be a host name), dot segments, encoded dots and slashes
    private static final Pattern AMBIGUOUS_PATH = Pattern
            .compile("//|/\\.{1,2}(/|$)|%(2e|2f|5c|25)", Pattern.CASE_INSENSITIVE);

    // Printable ASCII without space and backslash
    private static final Pattern PLAIN_URL = Pattern.compile("/[!-\\[\\]-~]*");

    private final UserDao userService;
    private final ForwardAuthProperties properties;

    public ForwardAuthController(UserDao aUserService, ForwardAuthProperties aProperties)
    {
        userService = aUserService;
        properties = aProperties;
    }

    /**
     * Called by the reverse proxy for each request to another application.
     * 
     * @return the percent-encoded name of the current user in the {@value #HEADER_USER} header.
     */
    @GetMapping(WHOAMI_URL)
    public ResponseEntity<Void> whoami()
    {
        // The session may have been created before the user was disabled or deleted
        var user = userService.getSessionOwner();
        if (user == null || !user.isEnabled()) {
            return ResponseEntity.status(UNAUTHORIZED).build();
        }

        return ResponseEntity.noContent() //
                .header(HEADER_USER, UriUtils.encode(user.getUsername(), UTF_8)) //
                .build();
    }

    /**
     * The reverse proxy sends users here who are not logged in yet. This URL is protected like any
     * page of the application, so users have to log in and are then brought back here - no matter
     * how they log in. Then they can be sent on to where they came from.
     */
    @GetMapping(LOGIN_URL)
    public ResponseEntity<Void> login(
            @RequestParam(name = PARAM_RETURN, required = false) String aReturnUrl,
            HttpServletRequest aRequest)
    {
        // Set the header directly so it remains relative to the host which the browser used
        return ResponseEntity.status(FOUND) //
                .header(LOCATION, returnUrlOrHome(aReturnUrl, aRequest)) //
                .build();
    }

    /**
     * Other applications can send a form here to log the user out. This ends the session, so the
     * user is logged out of this application and of all others which reuse its login.
     */
    @PostMapping(LOGOUT_URL)
    public ResponseEntity<Void> logout(
            @RequestParam(name = PARAM_RETURN, required = false) String aReturnUrl,
            HttpServletRequest aRequest, HttpServletResponse aResponse)
    {
        new SecurityContextLogoutHandler().logout(aRequest, aResponse,
                SecurityContextHolder.getContext().getAuthentication());

        return ResponseEntity.status(SEE_OTHER) //
                .header(LOCATION, returnUrlOrHome(aReturnUrl, aRequest)) //
                .build();
    }

    private String returnUrlOrHome(String aReturnUrl, HttpServletRequest aRequest)
    {
        return isAllowedReturnUrl(aReturnUrl) ? aReturnUrl : aRequest.getContextPath() + "/";
    }

    boolean isAllowedReturnUrl(String aUrl)
    {
        if (aUrl == null || !PLAIN_URL.matcher(aUrl).matches()) {
            return false;
        }

        var path = aUrl.split("[?#]", 2)[0];
        if (AMBIGUOUS_PATH.matcher(path).find()) {
            return false;
        }

        return properties.getReturnPaths().stream() //
                .filter(allowed -> allowed.startsWith("/")) //
                .map(allowed -> stripEnd(allowed, "/")) //
                .anyMatch(allowed -> path.equals(allowed) || path.startsWith(allowed + "/"));
    }
}
