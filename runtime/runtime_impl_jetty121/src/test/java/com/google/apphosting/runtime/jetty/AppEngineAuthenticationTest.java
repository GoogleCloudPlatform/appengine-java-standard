/*
 * Copyright 2026 Google LLC
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 */

package com.google.apphosting.runtime.jetty;

import static com.google.common.truth.Truth.assertWithMessage;

import java.lang.reflect.Method;
import org.eclipse.jetty.ee8.nested.ServletConstraint;
import org.eclipse.jetty.ee8.security.Authenticator;
import org.eclipse.jetty.ee8.security.ConstraintMapping;
import org.eclipse.jetty.ee8.security.ConstraintSecurityHandler;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.junit.runners.JUnit4;

/**
 * Tests which paths {@link AppEngineAuthentication} exempts from the app's security constraints.
 */
@RunWith(JUnit4.class)
public final class AppEngineAuthenticationTest {

  /** Returns a security handler with an admin constraint on each path spec. */
  private static ConstraintSecurityHandler handlerWithAdminConstraints(String... pathSpecs) {
    ConstraintSecurityHandler handler = new ConstraintSecurityHandler();
    for (String pathSpec : pathSpecs) {
      ConstraintMapping mapping = new ConstraintMapping();
      mapping.setConstraint(new ServletConstraint("admin_only", "admin"));
      mapping.setPathSpec(pathSpec);
      handler.addConstraintMapping(mapping);
    }
    AppEngineAuthentication.configureSecurityHandler(handler);
    return handler;
  }

  /** Calls the private {@code AppEngineAuthenticator.isLoginOrErrorPage(String)}. */
  private static boolean skipsAuthentication(ConstraintSecurityHandler handler, String uri)
      throws Exception {
    Authenticator authenticator = handler.getAuthenticator();
    Method method = authenticator.getClass().getDeclaredMethod("isLoginOrErrorPage", String.class);
    method.setAccessible(true);
    return (boolean) method.invoke(authenticator, uri);
  }

  private static void assertSkips(ConstraintSecurityHandler handler, String... uris)
      throws Exception {
    for (String uri : uris) {
      assertWithMessage("%s should skip authentication", uri)
          .that(skipsAuthentication(handler, uri))
          .isTrue();
    }
  }

  private static void assertEnforces(ConstraintSecurityHandler handler, String... uris)
      throws Exception {
    for (String uri : uris) {
      assertWithMessage("%s should require authentication", uri)
          .that(skipsAuthentication(handler, uri))
          .isFalse();
    }
  }

  @Test
  public void siteWideConstraint_ahPathsStillSkipAuthentication() throws Exception {
    ConstraintSecurityHandler handler = handlerWithAdminConstraints("/*");

    // Unchanged behavior: a constraint on /* does not apply to /_ah/ paths, so lifecycle requests
    // and Cloud Endpoints keep working.
    assertSkips(
        handler,
        "/_ah/start",
        "/_ah/warmup",
        "/_ah/background",
        "/_ah/snapshot",
        "/_ah/spi/foo",
        "/_ah/api/bar/v1",
        "/_ah/admin");
    assertEnforces(handler, "/", "/admin", "/x/_ah/login");
  }

  @Test
  public void constraintOnAhPath_isEnforced() throws Exception {
    ConstraintSecurityHandler handler = handlerWithAdminConstraints("/_ah/admin");

    assertEnforces(handler, "/_ah/admin");
    // Other /_ah/ paths are not named by the constraint.
    assertSkips(handler, "/_ah/admin/datastore", "/_ah/spi/foo", "/_ah/warmup");
  }

  @Test
  public void constraintOnAllAhPaths_lifecyclePathsStillSkipAuthentication() throws Exception {
    ConstraintSecurityHandler handler = handlerWithAdminConstraints("/_ah/*");

    assertEnforces(
        handler, "/_ah/admin", "/_ah/remote_api", "/_ah/queue/__deferred__", "/_ah/spi/foo");
    assertSkips(
        handler,
        "/_ah/login",
        "/_ah/logout",
        "/_ah/start",
        "/_ah/stop",
        "/_ah/warmup",
        "/_ah/background",
        "/_ah/snapshot");
  }

  @Test
  public void runtimeDeferredQueueConstraint_isEnforced() throws Exception {
    // The runtime adds this admin constraint itself (AppEngineWebAppContext.startWebapp).
    ConstraintSecurityHandler handler = handlerWithAdminConstraints("/_ah/queue/__deferred__");

    assertEnforces(handler, "/_ah/queue/__deferred__");
    assertSkips(handler, "/_ah/queue/other");
  }

  @Test
  public void noConstraints_ahPathsSkipAuthentication() throws Exception {
    ConstraintSecurityHandler handler = handlerWithAdminConstraints();

    assertSkips(handler, "/_ah/admin", "/_ah/remote_api");
    assertEnforces(handler, "/");
  }
}
