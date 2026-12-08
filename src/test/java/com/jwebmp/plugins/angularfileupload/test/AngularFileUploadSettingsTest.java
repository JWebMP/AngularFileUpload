package com.jwebmp.plugins.angularfileupload.test;

import com.jwebmp.plugins.angularfileupload.AngularFileUploadSettings;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class AngularFileUploadSettingsTest
{
    @AfterEach
    void clear()
    {
        System.clearProperty(AngularFileUploadSettings.DIRECTORY_PROPERTY);
        System.clearProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY);
        System.clearProperty(AngularFileUploadSettings.ALLOWED_TYPES_PROPERTY);
    }

    @Test
    void defaultsAreABoundedSizeAndNoTypeRestriction()
    {
        AngularFileUploadSettings settings = AngularFileUploadSettings.fromEnvironment();
        assertEquals(Path.of(AngularFileUploadSettings.DEFAULT_DIRECTORY), settings.directory());
        assertEquals(10L * 1024 * 1024, settings.maxFileSize());
        assertTrue(settings.allowedContentTypes().isEmpty());
        assertTrue(settings.allows("anything/at-all", "x.bin"));
    }

    @Test
    void readsSystemProperties()
    {
        System.setProperty(AngularFileUploadSettings.DIRECTORY_PROPERTY, "build/up");
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "2048");
        System.setProperty(AngularFileUploadSettings.ALLOWED_TYPES_PROPERTY, " Image/PNG , .PDF,text/* ,");
        AngularFileUploadSettings settings = AngularFileUploadSettings.fromEnvironment();
        assertEquals(Path.of("build/up"), settings.directory());
        assertEquals(2048, settings.maxFileSize());
        assertEquals(List.of("image/png", ".pdf", "text/*"), settings.allowedContentTypes());
    }

    @Test
    void rejectsAnUnusableSize()
    {
        System.setProperty(AngularFileUploadSettings.MAX_FILE_SIZE_PROPERTY, "lots");
        assertThrows(IllegalArgumentException.class, AngularFileUploadSettings::fromEnvironment);
        assertThrows(IllegalArgumentException.class, () -> new AngularFileUploadSettings(Path.of("x"), 0, List.of()));
        assertThrows(IllegalArgumentException.class, () -> new AngularFileUploadSettings(null, 1, List.of()));
    }

    @Test
    void matchesExactTypesWildcardsAndExtensionsIgnoringParametersAndCase()
    {
        AngularFileUploadSettings settings = new AngularFileUploadSettings(Path.of("x"), 1, List.of("image/png", "text/*", ".pdf"));
        assertTrue(settings.allows("image/png", "a.png"));
        assertTrue(settings.allows("IMAGE/PNG; charset=binary", "a.png"));
        assertTrue(settings.allows("text/plain", "a.txt"));
        assertTrue(settings.allows("application/octet-stream", "Report.PDF"));
        assertFalse(settings.allows("image/jpeg", "a.jpg"));
        assertFalse(settings.allows(null, "a.exe"));
        assertFalse(settings.allows("application/x-msdownload", null));
    }
}
