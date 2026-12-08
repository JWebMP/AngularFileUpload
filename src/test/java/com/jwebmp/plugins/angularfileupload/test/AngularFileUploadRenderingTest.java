package com.jwebmp.plugins.angularfileupload.test;

import com.jwebmp.core.base.angular.client.annotations.angular.NgComponent;
import com.jwebmp.core.base.angular.client.services.interfaces.IComponent;
import com.jwebmp.core.base.angular.client.services.interfaces.INgComponent;
import com.jwebmp.core.base.html.DivSimple;
import com.jwebmp.plugins.angularfileupload.AngularFileUpload;
import com.jwebmp.plugins.angularfileupload.AngularFileUploadUI;
import com.jwebmp.core.base.angular.implementations.configurations.ConfigureImportReferences;
import com.jwebmp.core.base.html.Button;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;

import static org.junit.jupiter.api.Assertions.*;

class AngularFileUploadRenderingTest
{
    @NgComponent("upload-host")
    static class Host extends DivSimple<Host> implements INgComponent<Host>
    {
    }

    static class CustomUpload extends AngularFileUpload<CustomUpload>
    {
    }

    @AfterEach
    void resetAppFile()
    {
        IComponent.getCurrentAppFile().remove();
    }

    @Test
    void fluentSettersReturnTheGenericSelfTypeWithoutCasts()
    {
        CustomUpload upload = new CustomUpload();
        CustomUpload chained = upload.setInterceptorName("docs")
                                     .setAccept("image/*")
                                     .setMaxFileSize(10L)
                                     .setUploadUrl("/other");
        assertSame(upload, chained);

        AngularFileUploadUI<?> ui = upload.getUi();
        assertSame(ui, ui.setUploadButton(new Button<>("Pick")));
    }

    @Test
    void rejectsANonPositiveClientSideLimit()
    {
        assertThrows(IllegalArgumentException.class, () -> new AngularFileUpload<>().setMaxFileSize(0L));
    }

    @Test
    void componentTemplateHasTheFileInputProgressAndStatusBindings()
    {
        String html = new AngularFileUpload<>("pick").setAccept("image/*,.pdf")
                                                     .toString(true);

        assertTrue(html.contains("type=\"file\""), html);
        assertTrue(html.contains("id=\"pick\""), html);
        assertTrue(html.contains("(change)=\"onFileSelected($event)\""), html);
        assertTrue(html.contains("accept=\"image/*,.pdf\""), html);
        assertTrue(html.contains("#fileUploadpick"), html);
        assertTrue(html.contains("(click)=\"fileUploadpick.click()\""), html);
        assertTrue(html.contains("{{fileName() || \"No file uploaded yet.\"}}"), html);
        assertTrue(html.contains("<progress"), html);
        assertTrue(html.contains("[value]=\"progress()\""), html);
        assertTrue(html.contains("[attr.data-status]=\"status()\""), html);
        assertTrue(html.contains("{{message()}}"), html);
        assertTrue(html.contains("[disabled]=\"status() === 'uploading'\""), html);
        assertFalse(html.contains("interceptorName"), "inputs belong on the host tag, not the template: " + html);
    }

    @Test
    void generatedComponentPostsWithHttpClientAndReportsProgressCompletionAndRejection()
    {
        AngularFileUpload<?> upload = new AngularFileUpload<>();
        new ConfigureImportReferences().onComponentConfigured(null, upload);
        String ts = upload.renderClassTs()
                          .toString();

        assertTrue(ts.contains("import {HttpClient} from '@angular/common/http';"), ts);
        assertTrue(ts.contains("import {HttpEventType} from '@angular/common/http';"), ts);
        assertTrue(ts.contains("import {HttpErrorResponse} from '@angular/common/http';"), ts);
        assertTrue(ts.contains("selector:'angular-file-upload'"), ts);
        assertTrue(ts.contains("standalone:true"), ts);
        assertTrue(ts.contains("constructor( private http : HttpClient)"), ts);

        // signals so the view updates without zone.js
        assertTrue(ts.contains("readonly fileName = signal<string>('');"), ts);
        assertTrue(ts.contains("readonly progress = signal<number>(0);"), ts);
        assertTrue(ts.contains("readonly status = signal<string>('idle');"), ts);
        assertTrue(ts.contains("readonly message = signal<string>('');"), ts);

        // inputs
        for (String input : new String[]{"interceptorName", "componentId", "accept", "maxFileSize", "uploadUrl"})
        {
            assertTrue(ts.contains(input + " = input<any>();"), input + " missing in " + ts);
        }

        // selection, progress, completion, rejection
        assertTrue(ts.contains("onFileSelected(event : Event)"), ts);
        assertTrue(ts.contains("{reportProgress: true, observe: 'events'}"), ts);
        assertTrue(ts.contains("HttpEventType.UploadProgress"), ts);
        assertTrue(ts.contains("this.status.set('completed')"), ts);
        assertTrue(ts.contains("this.status.set('rejected')"), ts);
        assertTrue(ts.contains("error.status === 400 || error.status === 413 || error.status === 415"), ts);
        assertTrue(ts.contains("'The file is larger than '"), ts);
        assertTrue(ts.contains("this.http.post(this.uploadUrl() || '/angular-file-uploads'"), ts);
        assertTrue(ts.contains("formData.append('file', file, file.name)"), ts);

        // the old payload leaked browser storage to the server for nothing
        assertFalse(ts.contains("localStorage"), ts);
        assertFalse(ts.contains("sessionStorage"), ts);
    }

    @Test
    void hostingComponentTagCarriesTheConfiguredInputsAsAttributes(@TempDir File app)
    {
        IComponent.getCurrentAppFile().set(app);
        Host host = new Host();
        host.add(new AngularFileUpload<>("pick").setInterceptorName("docs")
                                                .setAccept("image/*,.pdf")
                                                .setMaxFileSize(1000L)
                                                .setUploadUrl("/custom-upload"));
        new ConfigureImportReferences().onComponentConfigured(null, host);

        String html = host.toString(0);
        assertTrue(html.contains("<angular-file-upload"), html);
        assertTrue(html.contains("interceptorName=\"docs\""), html);
        assertTrue(html.contains("componentId=\"pick\""), html);
        assertTrue(html.contains("accept=\"image/*,.pdf\""), html);
        assertTrue(html.contains("[maxFileSize]=\"1000\""), html);
        assertTrue(html.contains("uploadUrl=\"/custom-upload\""), html);
        assertFalse(html.contains("[interceptorName]=\"interceptorName\""),
                    "a bound input would reference a field the host does not have: " + html);
    }

    @Test
    void isTestedAsANamedJpmsModuleThatProvidesTheUploadRoute()
    {
        var descriptor = AngularFileUpload.class.getModule()
                                                .getDescriptor();
        assertNotNull(descriptor, "the plugin must be tested as a named JPMS module");
        assertEquals("com.jwebmp.angular.fileupload", descriptor.name());
        assertTrue(descriptor.provides()
                             .stream()
                             .anyMatch(p -> p.service()
                                             .equals("com.guicedee.vertx.web.spi.VertxRouterConfigurator")
                                     && p.providers()
                                         .contains("com.jwebmp.plugins.angularfileupload.implementations.AngularFileUploadRouterConfiguration")));
        assertTrue(descriptor.uses()
                             .contains("com.jwebmp.plugins.angularfileupload.OnFileUploadInterceptor"));
    }
}
