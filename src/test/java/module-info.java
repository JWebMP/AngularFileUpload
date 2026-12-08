import com.jwebmp.plugins.angularfileupload.OnFileUploadInterceptor;
import com.jwebmp.plugins.angularfileupload.test.RecordingInterceptors;

module com.jwebmp.angular.fileupload.test {
    requires com.jwebmp.angular.fileupload;
    requires com.jwebmp.core;
    requires com.jwebmp.core.angular;
    requires com.jwebmp.core.base.angular.client;
    requires com.guicedee.client;
    requires com.guicedee.guicedinjection;
    requires io.vertx.core;
    requires io.vertx.web;
    requires java.net.http;
    requires org.junit.jupiter.api;

    provides OnFileUploadInterceptor with
            RecordingInterceptors.Default,
            RecordingInterceptors.Small,
            RecordingInterceptors.Images,
            RecordingInterceptors.Boom;

    opens com.jwebmp.plugins.angularfileupload.test to
            com.google.guice,
            com.jwebmp.core,
            com.jwebmp.core.angular,
            tools.jackson.databind,
            org.junit.platform.commons;
}
