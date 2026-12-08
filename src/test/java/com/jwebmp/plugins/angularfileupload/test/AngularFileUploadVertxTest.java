package com.jwebmp.plugins.angularfileupload.test;

import com.guicedee.client.IGuiceContext;
import com.jwebmp.plugins.angularfileupload.AngularFileUploadSettings;
import io.vertx.core.json.JsonObject;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.ConnectException;
import java.net.ServerSocket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

/**
 * Starts the real Guiced Vert.x HTTP server (the entry point the JWebMP Vert.x fixture uses), so the global
 * {@code BodyHandler} and the upload route discovered through the module descriptor are exactly what an application
 * gets, and posts multipart uploads to it over loopback.
 */
class AngularFileUploadVertxTest
{
    private static int port;
    private static Path vertxTemp;
    private static HttpClient client;
    private Path uploads;

    @BeforeAll
    static void startServer() throws Exception
    {
        try (ServerSocket free = new ServerSocket(0))
        {
            port = free.getLocalPort();
        }
        vertxTemp = Files.createTempDirectory("angular-file-upload-vertx");
        System.setProperty("HTTP_ENABLED", "true");
        System.setProperty("HTTP_HOST", "127.0.0.1");
        System.setProperty("HTTP_PORT", Integer.toString(port));
        // where the server wide BodyHandler streams the multipart parts before the route sees them
        System.setProperty("HTTP_UPLOADS_DIRECTORY", vertxTemp.toString());
        client = HttpClient.newBuilder()
                           .connectTimeout(Duration.ofSeconds(5))
                           .build();
        IGuiceContext.instance()
                     .inject();
    }

    @AfterAll
    static void stopServer()
    {
        IGuiceContext.instance()
                     .destroy();
        client.close();
    }

    @BeforeEach
    void freshUploadDirectory() throws IOException
    {
        uploads = Files.createTempDirectory("angular-file-upload-store");
        System.setProperty(AngularFileUploadSettings.DIRECTORY_PROPERTY, uploads.toString());
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "1000000");
        System.clearProperty(AngularFileUploadSettings.ALLOWED_TYPES_PROPERTY);
        RecordingInterceptors.RECEIVED.clear();
    }

    @AfterEach
    void clearSettings()
    {
        System.clearProperty(AngularFileUploadSettings.DIRECTORY_PROPERTY);
        System.clearProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY);
        System.clearProperty(AngularFileUploadSettings.ALLOWED_TYPES_PROPERTY);
    }

    private record Response(int status, String body, String contentType)
    {
        JsonObject json()
        {
            return new JsonObject(body);
        }
    }

    private static final String BOUNDARY = "----AngularFileUploadTestBoundary";

    private static byte[] multipart(Map<String, String> fields, String fileName, String fileType, byte[] content)
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        fields.forEach((name, value) -> write(out, "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"" + name + "\"\r\n\r\n" + value + "\r\n"));
        if (content != null)
        {
            write(out, "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + fileName + "\"\r\nContent-Type: " + fileType + "\r\n\r\n");
            out.writeBytes(content);
            write(out, "\r\n");
        }
        write(out, "--" + BOUNDARY + "--\r\n");
        return out.toByteArray();
    }

    private static void write(ByteArrayOutputStream out, String text)
    {
        out.writeBytes(text.getBytes(StandardCharsets.UTF_8));
    }

    private static Map<String, String> formFields(String interceptorName)
    {
        Map<String, String> fields = new LinkedHashMap<>();
        fields.put("action", "FileUpload");
        fields.put("interceptorName", interceptorName);
        fields.put("id", "pick");
        return fields;
    }

    /**
     * The Guiced server finishes binding on the Vert.x event loop after the injector returns, so retry the first
     * connections until it is listening.
     */
    private static Response send(HttpRequest.Builder request) throws Exception
    {
        long deadline = System.nanoTime() + Duration.ofSeconds(20).toNanos();
        while (true)
        {
            try
            {
                HttpResponse<String> response = client.send(request.timeout(Duration.ofSeconds(15))
                                                                   .build(), HttpResponse.BodyHandlers.ofString());
                return new Response(response.statusCode(), response.body(), response.headers()
                                                                                    .firstValue("content-type")
                                                                                    .orElse(""));
            }
            catch (ConnectException notListeningYet)
            {
                if (System.nanoTime() > deadline)
                {
                    throw notListeningYet;
                }
                Thread.sleep(100);
            }
        }
    }

    private static HttpRequest.Builder post(String contentType)
    {
        return HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/angular-file-uploads"))
                          .header("Content-Type", contentType);
    }

    private static Response upload(String interceptorName, String fileName, String fileType, byte[] content) throws Exception
    {
        return send(post("multipart/form-data; boundary=" + BOUNDARY)
                            .POST(HttpRequest.BodyPublishers.ofByteArray(multipart(formFields(interceptorName), fileName, fileType, content))));
    }

    private List<Path> storedFiles() throws IOException
    {
        try (Stream<Path> files = Files.list(uploads))
        {
            return files.toList();
        }
    }

    private static long leftoverTemporaryFiles() throws IOException
    {
        try (Stream<Path> files = Files.walk(vertxTemp))
        {
            return files.filter(Files::isRegularFile)
                        .count();
        }
    }

    private static void assertRejected(Response response, int status, String reason)
    {
        assertEquals(status, response.status(), response.body());
        assertTrue(response.contentType().startsWith("application/json"), response.contentType());
        assertEquals("rejected", response.json().getString("status"), response.body());
        assertEquals(reason, response.json().getString("reason"), response.body());
        assertFalse(response.json().getString("message", "").isBlank());
    }

    @Test
    void storesTheUploadedBytesAndTellsTheInterceptorWhereTheyAre() throws Exception
    {
        byte[] content = new byte[300_000];
        new Random(42).nextBytes(content);

        Response response = upload("", "photo.png", "image/png", content);

        assertEquals(201, response.status(), response.body());
        assertEquals("completed", response.json().getString("status"));
        JsonObject file = response.json().getJsonArray("files").getJsonObject(0);
        assertEquals("photo.png", file.getString("name"));
        assertEquals(300_000, file.getInteger("size"));
        assertEquals("image/png", file.getString("contentType"));
        assertFalse(response.body().contains(uploads.toString()), "the server path must not be disclosed");

        List<Path> stored = storedFiles();
        assertEquals(1, stored.size());
        assertEquals(file.getString("id"), stored.getFirst().getFileName().toString());
        assertTrue(stored.getFirst().getFileName().toString().endsWith("-photo.png"));
        assertArrayEquals(content, Files.readAllBytes(stored.getFirst()), "stored bytes must equal the bytes sent");

        assertEquals(1, RecordingInterceptors.RECEIVED.size());
        RecordingInterceptors.Received received = RecordingInterceptors.RECEIVED.getFirst();
        assertEquals("photo.png", received.fileName());
        assertEquals("image/png", received.contentType());
        assertEquals(stored.getFirst().toAbsolutePath().normalize(), received.stored().toAbsolutePath().normalize());
        assertArrayEquals(content, received.bytes());
        assertEquals("pick", received.attributes().get("id"));
        assertEquals("FileUpload", received.attributes().get("action"));

        assertEquals(0, leftoverTemporaryFiles(), "the streamed temporary file must not linger");
    }

    @Test
    void aChunkedUploadWithoutAContentLengthIsStoredToo() throws Exception
    {
        byte[] content = "streamed without a declared length".getBytes(StandardCharsets.UTF_8);
        byte[] body = multipart(formFields(""), "notes.txt", "text/plain", content);

        Response response = send(post("multipart/form-data; boundary=" + BOUNDARY)
                                         .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))));

        assertEquals(201, response.status(), response.body());
        assertArrayEquals(content, Files.readAllBytes(storedFiles().getFirst()));
    }

    @Test
    void aFileNameCannotEscapeTheUploadDirectory() throws Exception
    {
        Response response = upload("", "..\\..\\evil name.sh", "text/plain", "x".getBytes(StandardCharsets.UTF_8));

        assertEquals(201, response.status(), response.body());
        List<Path> stored = storedFiles();
        assertEquals(1, stored.size());
        assertTrue(stored.getFirst().getFileName().toString().endsWith("-evil_name.sh"), stored.toString());
        assertEquals(uploads, stored.getFirst().getParent());
    }

    @Test
    void anUploadWithNoMatchingInterceptorIsStillStored() throws Exception
    {
        Response response = upload("nobody-listens", "a.txt", "text/plain", "abc".getBytes(StandardCharsets.UTF_8));

        assertEquals(201, response.status(), response.body());
        assertEquals(1, storedFiles().size());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
    }

    // --- rejected files ---

    @Test
    void aFileOverTheLimitIsRejectedWith413AndLeavesNothingBehind() throws Exception
    {
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "1000");

        Response response = upload("", "big.bin", "application/octet-stream", new byte[5000]);

        assertRejected(response, 413, "too-large");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
        Thread.sleep(300);
        assertEquals(0, leftoverTemporaryFiles(), "the streamed temporary file of a rejected upload must be removed");
    }

    @Test
    void aDeclaredContentLengthFarOverTheLimitIsRefusedBeforeTheBodyIsRead() throws Exception
    {
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "1000");

        Response response = upload("", "huge.bin", "application/octet-stream", new byte[700_000]);

        assertRejected(response, 413, "too-large");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
        assertEquals(0, leftoverTemporaryFiles(), "nothing was streamed to disk");
    }

    @Test
    void anOversizedChunkedUploadIsStillRejectedAfterStreaming() throws Exception
    {
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "1000");
        byte[] body = multipart(formFields(""), "huge.bin", "application/octet-stream", new byte[700_000]);

        Response response = send(post("multipart/form-data; boundary=" + BOUNDARY)
                                         .POST(HttpRequest.BodyPublishers.ofInputStream(() -> new ByteArrayInputStream(body))));

        assertRejected(response, 413, "too-large");
        assertTrue(storedFiles().isEmpty());
        Thread.sleep(300);
        assertEquals(0, leftoverTemporaryFiles());
    }

    @Test
    void anInterceptorCanTightenTheLimit() throws Exception
    {
        Response response = upload("small", "twenty.bin", "application/octet-stream", new byte[20]);

        assertRejected(response, 413, "too-large");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());

        assertEquals(201, upload("small", "five.bin", "application/octet-stream", new byte[5]).status());
        assertEquals(1, RecordingInterceptors.RECEIVED.size());
    }

    @Test
    void aTypeThatIsNotAllowedIsRejectedWith415() throws Exception
    {
        System.setProperty(AngularFileUploadSettings.ALLOWED_TYPES_PROPERTY, "image/png,.txt");

        Response blocked = upload("", "setup.exe", "application/x-msdownload", "MZ".getBytes(StandardCharsets.UTF_8));

        assertRejected(blocked, 415, "type-not-allowed");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
        Thread.sleep(300);
        assertEquals(0, leftoverTemporaryFiles());

        assertEquals(201, upload("", "pic.png", "image/png", new byte[10]).status());
        assertEquals(201, upload("", "notes.txt", "application/octet-stream", new byte[10]).status(), "an allowed extension passes");
        assertEquals(2, storedFiles().size());
    }

    @Test
    void anInterceptorCanNarrowTheAllowedTypes() throws Exception
    {
        Response blocked = upload("images", "doc.pdf", "application/pdf", new byte[10]);

        assertRejected(blocked, 415, "type-not-allowed");
        assertTrue(storedFiles().isEmpty());

        assertEquals(201, upload("images", "pic.jpg", "image/jpeg", new byte[10]).status());
        assertEquals(1, RecordingInterceptors.RECEIVED.size());
    }

    @Test
    void anEmptyFileIsRejectedWith400() throws Exception
    {
        Response response = upload("", "empty.txt", "text/plain", new byte[0]);

        assertRejected(response, 400, "empty-file");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
    }

    @Test
    void aRequestWithNoFileIsRejectedWith400() throws Exception
    {
        Response response = upload("", null, null, null);

        assertRejected(response, 400, "no-file");
        assertTrue(storedFiles().isEmpty());
        assertTrue(RecordingInterceptors.RECEIVED.isEmpty());
    }

    @Test
    void moreThanOneFileIsRejectedWith400() throws Exception
    {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        for (String name : List.of("one.txt", "two.txt"))
        {
            write(out, "--" + BOUNDARY + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"" + name + "\"\r\nContent-Type: text/plain\r\n\r\nabc\r\n");
        }
        write(out, "--" + BOUNDARY + "--\r\n");

        Response response = send(post("multipart/form-data; boundary=" + BOUNDARY).POST(HttpRequest.BodyPublishers.ofByteArray(out.toByteArray())));

        assertRejected(response, 400, "too-many-files");
        assertTrue(storedFiles().isEmpty());
    }

    @Test
    void aRequestThatIsNotMultipartIsRejectedWith415() throws Exception
    {
        Response response = send(post("application/json").POST(HttpRequest.BodyPublishers.ofString("{\"file\":\"nope\"}")));

        assertRejected(response, 415, "unsupported-request");
        assertTrue(storedFiles().isEmpty());
    }

    @Test
    void aFailingInterceptorAnswers500AndTheStoredFileIsRemoved() throws Exception
    {
        Response response = upload("boom", "a.txt", "text/plain", "abc".getBytes(StandardCharsets.UTF_8));

        assertEquals(500, response.status(), response.body());
        assertEquals("rejected", response.json().getString("status"));
        assertEquals("interceptor-failed", response.json().getString("reason"));
        assertTrue(storedFiles().isEmpty(), "a file nobody accepted must not stay in the upload directory");
    }

    @Test
    void theUploadRouteOnlyAnswersPost() throws Exception
    {
        Response response = send(HttpRequest.newBuilder(URI.create("http://127.0.0.1:" + port + "/angular-file-uploads")).GET());

        assertTrue(response.status() == 404 || response.status() == 405, "was " + response.status());
    }
}
