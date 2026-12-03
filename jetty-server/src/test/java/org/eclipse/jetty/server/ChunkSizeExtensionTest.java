//
//  ========================================================================
//  Copyright (c) 1995-2022 Mort Bay Consulting Pty Ltd and others.
//  ------------------------------------------------------------------------
//  All rights reserved. This program and the accompanying materials
//  are made available under the terms of the Eclipse Public License v1.0
//  and Apache License v2.0 which accompanies this distribution.
//
//      The Eclipse Public License is available at
//      http://www.eclipse.org/legal/epl-v10.html
//
//      The Apache License v2.0 is available at
//      http://www.opensource.org/licenses/apache2.0.php
//
//  You may elect to redistribute this code under either of these licenses.
//  ========================================================================
//

package org.eclipse.jetty.server;

import java.io.IOException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;

import org.eclipse.jetty.http.HttpCompliance;
import org.eclipse.jetty.http.HttpStatus;
import org.eclipse.jetty.http.HttpTester;
import org.eclipse.jetty.server.handler.AbstractHandler;
import org.eclipse.jetty.util.IO;
import org.eclipse.jetty.util.log.StacklessLogging;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import static org.hamcrest.MatcherAssert.assertThat;
import static org.hamcrest.Matchers.equalTo;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.not;

public class ChunkSizeExtensionTest
{
    private Server _server;
    private LocalConnector _connector;
    private final List<String> _uris = new CopyOnWriteArrayList<>();

    private void start() throws Exception
    {
        start(HttpCompliance.RFC7230);
    }

    private void start(HttpCompliance compliance) throws Exception
    {
        _server = new Server();
        _connector = new LocalConnector(_server, new HttpConnectionFactory(new HttpConfiguration(), compliance));
        _server.addConnector(_connector);
        _server.setHandler(new AbstractHandler()
        {
            @Override
            public void handle(String target, Request baseRequest, HttpServletRequest request, HttpServletResponse response) throws IOException
            {
                baseRequest.setHandled(true);
                _uris.add(request.getRequestURI());
                String content;
                try
                {
                    content = IO.toString(request.getInputStream());
                }
                catch (IOException x)
                {
                    response.sendError(HttpStatus.BAD_REQUEST_400);
                    return;
                }
                response.setStatus(HttpStatus.OK_200);
                response.getWriter().print("content=" + content);
            }
        });
        _server.start();
    }

    @AfterEach
    public void dispose() throws Exception
    {
        if (_server != null)
            _server.stop();
    }

    private HttpTester.Response send(String request) throws Exception
    {
        try (StacklessLogging ignored = new StacklessLogging(HttpChannel.class))
        {
            return HttpTester.parseResponse(_connector.getResponse(request));
        }
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionNoValue(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "10$W;$Wext\r\n" +
            "0123456789ABCDEF\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123456789ABCDEF"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionWithValue(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1$W;$Wext$W=$Wval\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=X"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testExtensionWithQuotedValue(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1$W;$Wext$W=$W\"val\"\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=X"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsNoValues(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W;$Wext2\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsWithValues(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W=$W1$W;$Wext2$W=$W2\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testMultipleExtensionsWithQuotes(boolean bws) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "4$W;$Wext1$W=$W\"1\"$W;$Wext2$W=$W\"2\"\r\n" +
            "0123\r\n" +
            "0\r\n" +
            "\r\n").replace("$W", bws ? "\t" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123"));
    }

    @Test
    public void testEmptyExtension() throws Exception
    {
        start();

        // Cannot legally have an empty extension block after the ';' character.
        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a;\r\n" +
            "0123456789\r\n" +
            "0\r\n" +
            "\r\n";
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.BAD_REQUEST_400));
    }

    @Test
    public void testQuotesWithinQuotes() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "1;a=\"\\\"val\\\"\"\r\n" +
            "X\r\n" +
            "0\r\n" +
            "\r\n";
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=X"));
    }

    @ParameterizedTest
    @ValueSource(booleans = {false, true})
    public void testTerminalChunkWithExtension(boolean quoted) throws Exception
    {
        start();

        String request = ("POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext=$Q1$Q\r\n" +
            "\r\n").replace("$Q", quoted ? "\"" : "");
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123456789"));
    }

    @Test
    public void testTerminalChunkWithExtensionNoValue() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext\r\n" +
            "\r\n";
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123456789"));
    }

    @Test
    public void testTerminalChunkWithExtensionWithTrailers() throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "a\r\n" +
            "0123456789\r\n" +
            "0;ext\r\n" +
            "Trailer: value\r\n" +
            "\r\n";
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123456789"));
    }

    @Test
    public void testQuotedExtensionSmuggling() throws Exception
    {
        start();

        // A front-end honouring the quoted-string would see a single request,
        // so the CRLF inside the quotes must not end the chunk size line.
        String request = "POST /first HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            "2;ext=\"\r\n" +
            "xx\r\n" +
            "0\r\n" +
            "\r\n" +
            "GET /smuggled HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "\r\n" +
            "\"\r\n" +
            "xx\r\n" +
            "0\r\n" +
            "\r\n";
        String responses;
        try (StacklessLogging ignored = new StacklessLogging(HttpChannel.class))
        {
            responses = _connector.getResponses(request);
        }

        HttpTester.Response response = HttpTester.parseResponse(responses);
        assertThat(response.getStatus(), equalTo(HttpStatus.BAD_REQUEST_400));
        assertThat(_uris, not(hasItem("/smuggled")));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // Bare LF after the chunk size.
        "3D\n",
        // Bare LF after a chunk extension.
        "3D;!\n",
        "3D;ext=value\n",
        "3D;ext=\"value\"\n"
    })
    public void testBareLfChunkSizeLine(String chunkSizeLine) throws Exception
    {
        start();

        StringBuilder data = new StringBuilder();
        for (int i = 0; i < 0x3D; i++)
            data.append('x');

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            chunkSizeLine +
            data + "\r\n" +
            "0\r\n" +
            "\r\n";
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.BAD_REQUEST_400));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        // Bare LF after the chunk data.
        "a\r\n0123456789\n0\r\n\r\n",
        // Bare LF after the last chunk size.
        "a\r\n0123456789\r\n0\n\r\n",
        // Bare LF after a trailer.
        "a\r\n0123456789\r\n0\r\nTrailer: value\n\r\n",
        // Bare LF terminating the trailers.
        "a\r\n0123456789\r\n0\r\n\n"
    })
    public void testBareLfChunkTermination(String body) throws Exception
    {
        start();

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            body;
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), not(equalTo(HttpStatus.OK_200)));
    }

    @ParameterizedTest
    @ValueSource(strings = {
        "a\n0123456789\r\n0\r\n\r\n",
        "a;!\n0123456789\r\n0\r\n\r\n",
        "a\r\n0123456789\n0\r\n\r\n",
        "a\r\n0123456789\r\n0\n\r\n",
        "a\r\n0123456789\r\n0\r\n\n"
    })
    public void testBareLfChunkTerminationLegacy(String body) throws Exception
    {
        start(HttpCompliance.RFC7230_LEGACY);

        String request = "POST / HTTP/1.1\r\n" +
            "Host: localhost\r\n" +
            "Transfer-Encoding: chunked\r\n" +
            "\r\n" +
            body;
        HttpTester.Response response = send(request);

        assertThat(response.getStatus(), equalTo(HttpStatus.OK_200));
        assertThat(response.getContent(), equalTo("content=0123456789"));
    }
}
