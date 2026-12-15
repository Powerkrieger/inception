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
package de.tudarmstadt.ukp.inception.security.config;

import static de.tudarmstadt.ukp.inception.security.forwardauth.ForwardAuthController.FORWARD_AUTH_API_URL;
import static org.springframework.http.HttpStatus.UNAUTHORIZED;
import static org.springframework.security.config.http.SessionCreationPolicy.NEVER;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.RequestCacheConfigurer;
import org.springframework.security.core.session.SessionRegistry;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

import de.tudarmstadt.ukp.clarin.webanno.security.UserDao;
import de.tudarmstadt.ukp.inception.security.forwardauth.ForwardAuthController;
import de.tudarmstadt.ukp.inception.security.forwardauth.ForwardAuthProperties;
import de.tudarmstadt.ukp.inception.security.forwardauth.ForwardAuthPropertiesImpl;

@ConditionalOnWebApplication
@ConditionalOnProperty(name = "security.forward-auth.enabled", havingValue = "true")
@EnableConfigurationProperties(ForwardAuthPropertiesImpl.class)
public class InceptionSecurityForwardAuthAutoConfiguration
{
    @Bean
    public ForwardAuthController forwardAuthController(UserDao aUserService,
            ForwardAuthProperties aProperties)
    {
        return new ForwardAuthController(aUserService, aProperties);
    }

    /**
     * Like the filter chain for the rest of the UI API (which comes after this one), but tells "not
     * logged in" (401) from "not allowed" (403) and refuses sessions that were expired because the
     * user was deleted or lost a role.
     */
    @Order(999)
    @Bean
    public SecurityFilterChain forwardAuthFilterChain(HttpSecurity aHttp,
            SessionRegistry aSessionRegistry)
        throws Exception
    {
        aHttp.securityMatcher(FORWARD_AUTH_API_URL + "/**");
        aHttp.authorizeHttpRequests(rules -> rules //
                .anyRequest().hasAnyRole("ADMIN", "USER"));
        // Saving the request would create a session
        aHttp.requestCache(RequestCacheConfigurer::disable);
        aHttp.sessionManagement(session -> session //
                .sessionCreationPolicy(NEVER) //
                .maximumSessions(-1) //
                .sessionRegistry(aSessionRegistry) //
                .expiredSessionStrategy(
                        event -> event.getResponse().setStatus(UNAUTHORIZED.value())));
        aHttp.exceptionHandling(exceptions -> exceptions //
                .authenticationEntryPoint(new HttpStatusEntryPoint(UNAUTHORIZED)));
        return aHttp.build();
    }
}
