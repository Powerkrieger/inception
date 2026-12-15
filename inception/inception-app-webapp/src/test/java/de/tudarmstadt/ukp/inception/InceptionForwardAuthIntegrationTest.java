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
package de.tudarmstadt.ukp.inception;

import static de.tudarmstadt.ukp.clarin.webanno.security.model.Role.ROLE_USER;
import static java.lang.System.getProperty;
import static java.lang.System.setProperty;
import static java.net.URLEncoder.encode;
import static java.net.http.HttpResponse.BodyHandlers.ofString;
import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;

import java.net.CookieManager;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpRequest.BodyPublishers;
import java.net.http.HttpResponse;
import java.nio.file.Path;
import java.util.Properties;
import java.util.regex.Pattern;

import org.apache.logging.log4j.LogManager;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.springframework.context.ConfigurableApplicationContext;

import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.clarin.webanno.security.model.User;

public class InceptionForwardAuthIntegrationTest
{
    private static final String USER = "anna";
    private static final String PASSWORD = "correct-horse-battery";
    private static final String WHOAMI = "/ui/api/forward-auth/whoami";
    private static final String LOGIN = "/ui/forward-auth/login";
    private static final String LOGOUT = "/ui/forward-auth/logout";
    private static final String HEADER_USER = "X-Inception-User";

    static @TempDir Path appHome;
    static ConfigurableApplicationContext context;
    static UserDao userService;
    static String oldHeadless;
    static String baseUrl;

    private HttpClient client;

    @BeforeAll
    static void setupClass()
    {
        oldHeadless = getProperty("java.awt.headless");
        setProperty("java.awt.headless", "true");

        var properties = new Properties();
        properties.setProperty("server.port", "0");
        properties.setProperty("spring.main.banner-mode", "off");
        properties.setProperty("database.url", "jdbc:hsqldb:mem:forwardauth;hsqldb.tx=mvcc");
        properties.setProperty("spring.jpa.hibernate.ddl-auto", "create-drop");
        properties.setProperty("inception.home", appHome.toString());
        properties.setProperty("security.forward-auth.enabled", "true");
        properties.setProperty("security.forward-auth.return-paths", "/viewer/,/chooser/");

        context = INCEpTION.start(new String[] {}, properties, INCEpTION.class);
        baseUrl = "http://localhost:" + context.getEnvironment().getProperty("local.server.port");
        userService = context.getBean(UserDao.class);
    }

    @AfterAll
    static void teardownClass()
    {
        context.close();
        LogManager.shutdown();
        if (oldHeadless == null) {
            System.getProperties().remove("java.awt.headless");
        }
        else {
            setProperty("java.awt.headless", oldHeadless);
        }
    }

    @BeforeEach
    void setup()
    {
        client = HttpClient.newBuilder().cookieHandler(new CookieManager()).build();
        userService.create(User.builder().withUsername(USER).withPassword(PASSWORD)
                .withRoles(ROLE_USER).withEnabled(true).build());
    }

    @AfterEach
    void teardown()
    {
        if (userService.exists(USER)) {
            userService.delete(USER);
        }
    }

    @Test
    void thatAnonymousRequestIsRefusedWithoutCreatingSession() throws Exception
    {
        var response = get(WHOAMI);

        assertThat(response.statusCode()).isEqualTo(401);
        assertThat(response.headers().firstValue(HEADER_USER)).isEmpty();
        assertThat(response.headers().firstValue("Set-Cookie")).isEmpty();
    }

    @Test
    void thatUserComesBackAfterLogin() throws Exception
    {
        var response = login(LOGIN + "?return=/chooser/list");

        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(location(response)).isEqualTo("/chooser/list");

        var whoami = get(WHOAMI);
        assertThat(whoami.statusCode()).isEqualTo(204);
        assertThat(whoami.headers().firstValue(HEADER_USER)).contains(USER);

        // Already logged in - no need to see the login page again
        assertThat(location(get(LOGIN + "?return=/viewer/"))).isEqualTo("/viewer/");
    }

    @Test
    void thatUserComesBackAfterMistypingPassword() throws Exception
    {
        var loginUrl = openLoginPage(LOGIN + "?return=/viewer/");

        var response = submitLoginForm(loginUrl, "wrong");
        assertThat(get(WHOAMI).statusCode()).isEqualTo(401);
        if (response.statusCode() == 302) {
            loginUrl = loginUrl.resolve(location(response));
        }

        response = submitLoginForm(loginUrl, PASSWORD);
        assertThat(response.statusCode()).isEqualTo(302);
        var target = URI.create(baseUrl).resolve(location(response));
        assertThat(target.getPath()).isEqualTo(LOGIN);
        assertThat(location(client.send(page(target).GET().build(), ofString())))
                .isEqualTo("/viewer/");
    }

    @Test
    void thatUserCanLogOut() throws Exception
    {
        login(LOGIN + "?return=/viewer/");
        assertThat(get(WHOAMI).statusCode()).isEqualTo(204);

        // Merely opening the address (e.g. through a link or image) does not log out
        get(LOGOUT + "?return=/viewer/");
        assertThat(get(WHOAMI).statusCode()).isEqualTo(204);

        var response = client.send(page(URI.create(baseUrl + LOGOUT + "?return=/viewer/"))
                .POST(BodyPublishers.noBody()).build(), ofString());
        assertThat(response.statusCode()).isEqualTo(303);
        assertThat(location(response)).isEqualTo("/viewer/");
        assertThat(get(WHOAMI).statusCode()).isEqualTo(401);
    }

    @Test
    void thatUserIsNotSentToAnotherHostAfterLogin() throws Exception
    {
        assertThat(location(login(LOGIN + "?return=//evil.example/viewer/"))).isEqualTo("/");
    }

    @Test
    void thatDisabledUserIsRefused() throws Exception
    {
        login(LOGIN + "?return=/viewer/");
        var user = userService.get(USER);
        user.setEnabled(false);
        userService.update(user);

        assertThat(get(WHOAMI).statusCode()).isEqualTo(401);
    }

    @Test
    void thatDeletedUserIsRefused() throws Exception
    {
        login(LOGIN + "?return=/viewer/");
        userService.delete(USER);

        assertThat(get(WHOAMI).statusCode()).isEqualTo(401);
    }

    /**
     * Opens the given protected page, fills in the login page to which this leads, and follows the
     * redirect back to the protected page.
     */
    private HttpResponse<String> login(String aUrl) throws Exception
    {
        var response = submitLoginForm(openLoginPage(aUrl), PASSWORD);
        assertThat(response.statusCode()).isEqualTo(302);
        var target = URI.create(baseUrl).resolve(location(response));
        assertThat(target.getPath()).isEqualTo(LOGIN);
        return client.send(page(target).GET().build(), ofString());
    }

    private URI openLoginPage(String aUrl) throws Exception
    {
        var response = get(aUrl);
        assertThat(response.statusCode()).isEqualTo(302);
        assertThat(location(response)).contains("/login.html");
        return URI.create(baseUrl).resolve(location(response));
    }

    private HttpResponse<String> submitLoginForm(URI aLoginUrl, String aPassword) throws Exception
    {
        var page = client.send(page(aLoginUrl).GET().build(), ofString());
        assertThat(page.statusCode()).isEqualTo(200);

        var form = Pattern
                .compile("<form[^>]*action=\"([^\"]+)\"[^>]*>(.*?)</form>", Pattern.DOTALL)
                .matcher(page.body());
        assertThat(form.find()).isTrue();
        var fields = new StringBuilder("username=" + USER + "&password=" + aPassword);
        var hidden = Pattern
                .compile("<input type=\"hidden\" name=\"([^\"]+)\"[^>]*value=\"([^\"]*)\"")
                .matcher(form.group(2));
        while (hidden.find()) {
            fields.append(
                    "&" + encode(hidden.group(1), UTF_8) + "=" + encode(hidden.group(2), UTF_8));
        }

        return client.send(page(aLoginUrl.resolve(form.group(1).replace("&amp;", "&"))) //
                .header("Content-Type", "application/x-www-form-urlencoded") //
                .header("Origin", baseUrl) //
                .POST(BodyPublishers.ofString(fields.toString())).build(), ofString());
    }

    private HttpResponse<String> get(String aUrl) throws Exception
    {
        return client.send(page(URI.create(baseUrl + aUrl)).GET().build(), ofString());
    }

    private static HttpRequest.Builder page(URI aUri)
    {
        return HttpRequest.newBuilder(aUri).header("Accept", "text/html");
    }

    private static String location(HttpResponse<?> aResponse)
    {
        return aResponse.headers().firstValue("Location").orElseThrow();
    }
}
