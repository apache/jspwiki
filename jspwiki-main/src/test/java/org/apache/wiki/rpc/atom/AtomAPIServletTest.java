package org.apache.wiki.rpc.atom;

import com.rometools.rome.feed.synd.SyndEntry;
import com.rometools.rome.feed.synd.SyndEntryImpl;
import com.rometools.rome.feed.synd.SyndFeed;
import com.rometools.rome.feed.synd.SyndFeedImpl;
import com.rometools.rome.io.SyndFeedOutput;
import jakarta.servlet.ServletConfig;
import jakarta.servlet.ServletContext;
import jakarta.servlet.ServletException;
import jakarta.servlet.ServletInputStream;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.apache.wiki.TestEngine;
import org.apache.wiki.api.core.Page;
import org.apache.wiki.pages.PageManager;
import org.apache.wiki.plugin.WeblogPlugin;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.security.Principal;
import java.util.List;
import java.util.Properties;
import org.apache.wiki.HttpMockFactory;
import org.apache.wiki.WikiSession;
import org.apache.wiki.api.core.Session;
import org.apache.wiki.api.exceptions.WikiException;
import org.apache.wiki.auth.SessionMonitor;
import org.apache.wiki.auth.WikiPrincipal;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Disabled;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AtomAPIServletTest {

    private static TestEngine testEngine;

    @Mock
    private ServletConfig servletConfig;
    @Mock
    private ServletContext servletContext;

    private HttpServletRequest request = HttpMockFactory.createHttpRequest();
    @Mock
    private HttpServletResponse response = HttpMockFactory.createHttpResponse();
    @Mock
    private HttpSession httpSession = HttpMockFactory.createHttpSession();
    private AtomAPIServlet servlet;
    private StringWriter responseWriter;
    private PrintWriter responsePrintWriter;

    @BeforeAll
    static void setUpEngine() {
        final Properties props = TestEngine.getTestProperties();

        props.setProperty("jspwiki.policy.file", new File("src/test/resources/jspwiki-testUserPolicy.policy").getAbsolutePath());

        testEngine = TestEngine.build(props);
    }

    @AfterAll
    static void tearDownEngine() {
        if (testEngine != null) {
            testEngine.stop();
        }
    }

    @BeforeEach
    void setUp() throws Exception {
        MockitoAnnotations.openMocks(this);
        responseWriter = new StringWriter();
        responsePrintWriter = new PrintWriter(responseWriter, true);
        when(servletConfig.getServletContext()).thenReturn(servletContext);
        //when( servletContext.getAttribute( TestEngine.ATTR_SPID ) ).thenReturn( null );
        // If your JSPWiki version resolves Engine from ServletContext via Wiki.engine().find(config):
        when(servletContext.getAttribute("org.apache.wiki.WikiEngine")).thenReturn(testEngine);
        when(request.getServletPath()).thenReturn("/atom");
        when(request.getRequestURI()).thenReturn("/wiki/atom/MainBlog");
        when(request.getContextPath()).thenReturn("/wiki");
        MockitoAnnotations.openMocks(this);
        lenient().when(response.getWriter()).thenReturn(responsePrintWriter);
        lenient().when(httpSession.getId()).thenReturn("test-session-id");
        lenient().when(request.getSession()).thenReturn(httpSession);
        request.authenticate(response);

        lenient().when(request.getSession(true)).thenReturn(httpSession);
        lenient().when(request.getSession(false)).thenReturn(httpSession);

        lenient().when(servletConfig.getServletContext()).thenReturn(servletContext);
        lenient().when(servletContext.getAttribute("org.apache.wiki.WikiEngine")).thenReturn(testEngine);

        // Request defaults for DefaultCommandResolver / WikiContext
        lenient().when(request.getServletPath()).thenReturn("/atom");
        lenient().when(request.getRequestURI()).thenReturn("/wiki/atom/MainBlog");
        lenient().when(request.getContextPath()).thenReturn("/wiki");

        servlet = new AtomAPIServlet();
        servlet.init(servletConfig);

    }

    @Test
    void testDoGetEntryStripsLeadingExclamationAndWritesAtom03() throws Exception {
        final String pageName = "TestBlog_blogentry_190101_1";
        testEngine.saveText(pageName, "!!Release Notes\n\nFirst body paragraph");

        when(request.getPathInfo()).thenReturn("/" + pageName);
        when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));

        servlet.doGet(request, response);

        verify(response).setContentType("application/x.atom+xml; charset=UTF-8");
        verify(response).setHeader("Content-Disposition", " attachment; filename=\"atom.xml\"");

        final String xml = responseWriter.toString();
        assertTrue(xml.contains("Release Notes"));
    }

    @Test
    void testDoGetListBlogsIncludesWeblogPages() throws Exception {
        final String blogPageName = "MainBlog";
        testEngine.saveText(blogPageName, "[{WeblogPlugin}]");

        final Page blogPage = testEngine.getManager(PageManager.class).getPage(blogPageName);
        assertNotNull(blogPage);
        blogPage.setAttribute(WeblogPlugin.ATTR_ISWEBLOG, "true");

        when(request.getPathInfo()).thenReturn("/");
        when(request.getScheme()).thenReturn("http");
        when(request.getServerName()).thenReturn("localhost");
        when(request.getServerPort()).thenReturn(8080);
        when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));

        servlet.doGet(request, response);

        final String xml = responseWriter.toString();
        assertTrue(xml.contains("atom/" + blogPageName));
        assertTrue(xml.contains("rss.jsp?page=" + blogPageName));
    }

    @Test
    @Disabled(value = "couldn't figure out how to get auth working in this context")
    void testDoPostCreatesBlogEntryInTestEngine() throws Exception {

        final SessionMonitor monitor = SessionMonitor.getInstance(testEngine);

// Authenticate `session` via testEngine's AuthenticationManager / JAAS callback
        // or WikiSession.guestSession(testEngine) + subject principals per your branch API.
        final String blogPageName = "AtomTargetBlog";
        testEngine.saveText(blogPageName, "Blog landing page");

        //final String blogPageName = "AtomTargetBlog";
        //final WeblogEntryPlugin wep = new WeblogEntryPlugin();
        //String newEntryPage = wep.getNewEntryPage( testEngine, blogPageName );
        //testEngine.saveText( newEntryPage, "Blog landing page" );
        final Principal principal = new WikiPrincipal("JanneJalkanen", WikiPrincipal.LOGIN_NAME);
        //session.getClass().getDeclaredField("m_userPrincipal").setAccessible(true);
        //session.getClass().getDeclaredField("m_userPrincipal").set(session, principal);

        //session.getClass().getDeclaredField("m_loginPrincipal").setAccessible(true);
        //session.getClass().getDeclaredField("m_loginPrincipal").set(session, principal);
        lenient().when(request.getUserPrincipal()).thenReturn(principal);
        //lenient().when( request.getRemoteUser() ).thenReturn( "JanneJalkanen" );
        //lenient().when(session.getUserPrincipal()).thenReturn(principal);
        Session wikiSession = WikiSession.getWikiSession(testEngine, request);
        final WikiSession session = (WikiSession) monitor.find(httpSession);

        final String atomXml = buildAtom03Xml("Posted Via Atom", "JanneJalkanen", "Entry body text");
        when(request.getPathInfo()).thenReturn("/" + blogPageName);
        when(request.getInputStream()).thenReturn(toInputStream(atomXml));

        servlet.doPost(request, response);
        System.out.println(responseWriter.toString());
        System.out.println(response.getStatus());
        //Assertions.assertEquals(200, response.getStatus(),responseWriter.toString());

        final PageManager pm = testEngine.getManager(PageManager.class);
        final boolean foundEntry = pm.getAllPages().stream()
                .anyMatch(p -> p.getName().startsWith(blogPageName + "_"));
        assertTrue(foundEntry, "Expected a new weblog entry page to be saved under " + blogPageName);
    }

    @Test
    void testDoPostMissingBlogPageThrowsServletException() {
        when(request.getPathInfo()).thenReturn("/DoesNotExistBlog");

        assertThrows(ServletException.class, () -> servlet.doPost(request, response));
    }

    @Test
    void testDoPostForbiddenWhenUserLacksEditPermission() throws Exception {

        final String blogPageName = "ProtectedBlog";
        testEngine.saveText(blogPageName, "Protected");

        final String atomXml = buildAtom03Xml("Blocked Post", "guest", "Should fail");
        when(request.getPathInfo()).thenReturn("/" + blogPageName);
        when(request.getInputStream()).thenReturn(toInputStream(atomXml));

        servlet.doPost(request, response);

        verify(response).sendError(
                eq(HttpServletResponse.SC_FORBIDDEN),
                eq("You do not have permission to add a blog entry to this page.")
        );
    }

    @Test
    void testDoGetMissingPageThrowsServletException() throws WikiException {
        when(request.getPathInfo()).thenReturn("/MissingEntry");
        //testEngine.saveText("MissingEntry", "test");
        assertThrows(ServletException.class, () -> servlet.doGet(request, response));
    }

    private static String buildAtom03Xml(final String title, final String author, final String body) throws Exception {
        final SyndFeed feed = new SyndFeedImpl();
        feed.setFeedType("atom_0.3");
        feed.setTitle(title);
        feed.setAuthor(author);

        final SyndEntry entry = new SyndEntryImpl();
        entry.setTitle(title);
        entry.setAuthor(author);
        feed.setEntries(List.of(entry));

        return new SyndFeedOutput().outputString(feed);
    }

    private static ServletInputStream toInputStream(final String content) {
        final byte[] bytes = content.getBytes(StandardCharsets.UTF_8);
        final ByteArrayInputStream bais = new ByteArrayInputStream(bytes);
        return new ServletInputStream() {
            @Override
            public int read() {
                return bais.read();
            }

            @Override
            public boolean isFinished() {
                return bais.available() == 0;
            }

            @Override
            public boolean isReady() {
                return true;
            }

            @Override
            public void setReadListener(final jakarta.servlet.ReadListener readListener) {
                // no-op
            }
        };
    }
}
