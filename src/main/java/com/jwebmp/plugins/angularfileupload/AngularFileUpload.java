package com.jwebmp.plugins.angularfileupload;

import com.jwebmp.core.base.angular.client.annotations.angular.NgComponent;
import com.jwebmp.core.base.angular.client.annotations.boot.NgBootImportProvider;
import com.jwebmp.core.base.angular.client.annotations.boot.NgBootImportReference;
import com.jwebmp.core.base.angular.client.annotations.components.NgInput;
import com.jwebmp.core.base.angular.client.annotations.constructors.NgConstructorParameter;
import com.jwebmp.core.base.angular.client.annotations.references.NgImportReference;
import com.jwebmp.core.base.angular.client.annotations.structures.NgMethod;
import com.jwebmp.core.base.angular.client.annotations.structures.NgSignal;
import com.jwebmp.core.base.angular.client.services.interfaces.INgComponent;
import com.jwebmp.core.base.html.DivSimple;
import com.jwebmp.core.base.html.inputs.InputFileType;

/**
 * An Angular 22 file upload: a native file input that posts the selected file with {@code HttpClient}, reports
 * progress and shows whether the file was completed, rejected or failed.
 * <p>
 * The generated component keeps its state in signals so it renders without zone.js: {@code fileName},
 * {@code progress} (0 to 100), {@code status} ({@code idle}, {@code uploading}, {@code completed}, {@code rejected},
 * {@code failed}) and {@code message}. A file that breaks the client side {@code accept} or {@code maxFileSize} input
 * is rejected before it is sent; the server answers {@code 400}, {@code 413} and {@code 415} for the same reasons and
 * those are shown as rejected as well. The file is posted as {@code multipart/form-data} to
 * {@code /angular-file-uploads} (see {@link com.jwebmp.plugins.angularfileupload.implementations.AngularFileUploadRouterConfiguration})
 * together with the {@code interceptorName} that selects the {@link OnFileUploadInterceptor} to call.
 *
 * @param <J> the concrete component type
 */
@NgComponent("angular-file-upload")
@NgSignal(referenceName = "fileName", value = "''", type = "string")
@NgSignal(referenceName = "progress", value = "0", type = "number")
@NgSignal(referenceName = "status", value = "'idle'", type = "string")
@NgSignal(referenceName = "message", value = "''", type = "string")
@NgImportReference(value = "signal", reference = "@angular/core")
@NgImportReference(value = "WritableSignal", reference = "@angular/core")
@NgImportReference(value = "HttpClient", reference = "@angular/common/http")
@NgImportReference(value = "HttpEventType", reference = "@angular/common/http")
@NgImportReference(value = "HttpErrorResponse", reference = "@angular/common/http")
@NgConstructorParameter("private http : HttpClient")
@NgBootImportReference(value = "provideHttpClient", reference = "@angular/common/http")
@NgBootImportProvider("provideHttpClient()")
@NgInput(value = "interceptorName", renderAttributeReference = false)
@NgInput(value = "componentId", renderAttributeReference = false)
@NgInput(value = "accept", renderAttributeReference = false)
@NgInput(value = "maxFileSize", renderAttributeReference = false)
@NgInput(value = "uploadUrl", renderAttributeReference = false)
@NgMethod("""
        onFileSelected(event : Event) {
            const input = event.target as HTMLInputElement;
            const file : File | undefined = input.files?.[0];
            if (!file) {
                return;
            }
            this.fileName.set(file.name);
            this.progress.set(0);
            const rejection = this.validate(file);
            if (rejection) {
                this.status.set('rejected');
                this.message.set(rejection);
                input.value = '';
                return;
            }
            this.status.set('uploading');
            this.message.set('');
            const formData = new FormData();
            this.send(formData);
            formData.append('file', file, file.name);
            this.http.post(this.uploadUrl() || '/angular-file-uploads', formData, {reportProgress: true, observe: 'events'})
                .subscribe({
                    next: (httpEvent : any) => {
                        if (httpEvent.type === HttpEventType.UploadProgress) {
                            this.progress.set(httpEvent.total ? Math.round(100 * httpEvent.loaded / httpEvent.total) : 0);
                        } else if (httpEvent.type === HttpEventType.Response) {
                            this.progress.set(100);
                            this.status.set('completed');
                            this.message.set('Upload complete');
                        }
                    },
                    error: (error : HttpErrorResponse) => {
                        const rejected = error.status === 400 || error.status === 413 || error.status === 415;
                        this.progress.set(0);
                        this.status.set(rejected ? 'rejected' : 'failed');
                        this.message.set(error.error?.message ?? error.message ?? 'Upload failed');
                    }
                });
            input.value = '';
        }""")
@NgMethod("""
        validate(file : File) : string {
            const limit = Number(this.maxFileSize());
            if (limit > 0 && file.size > limit) {
                return 'The file is larger than ' + limit + ' bytes';
            }
            if (file.size === 0) {
                return 'The file is empty';
            }
            const accepted = (this.accept() || '').split(',').map((a : string) => a.trim().toLowerCase()).filter((a : string) => a);
            if (accepted.length === 0) {
                return '';
            }
            const type = (file.type || '').toLowerCase();
            const name = file.name.toLowerCase();
            const allowed = accepted.some((a : string) => a === '*/*' || (a.startsWith('.') ? name.endsWith(a) : a.endsWith('/*') ? type.startsWith(a.slice(0, -1)) : a === type));
            return allowed ? '' : 'Files of type ' + (file.type || name) + ' are not accepted';
        }""")
@NgMethod("""
        send(data : FormData) : void {
            data.append('action', 'FileUpload');
            data.append('eventType', 'FileUpload');
            data.append('interceptorName', this.interceptorName() ?? '');
            data.append('id', this.componentId() ?? '');
            data.append('url', window.location.href);
            data.append('datetime', new Date().toISOString());
        }""")
@SuppressWarnings("unchecked")
public class AngularFileUpload<J extends AngularFileUpload<J>> extends DivSimple<J> implements INgComponent<J>
{
    private final InputFileType<?> fileInput;
    private final AngularFileUploadUI<?> ui;
    private final String componentId;

    private String interceptorName;
    private String accept;
    private Long maxFileSize;
    private String uploadUrl;

    public AngularFileUpload()
    {
        this("id");
    }

    public AngularFileUpload(String id)
    {
        componentId = id;
        fileInput = new InputFileType<>();
        fileInput.addClass("file-input");
        fileInput.addStyle("display", "none");
        fileInput.setID(id);
        fileInput.addAttribute("(change)", "onFileSelected($event)");
        fileInput.getProperties()
                 .put("noName", "true");
        ui = new AngularFileUploadUI<>(id);
    }

    /**
     * Selects the {@link OnFileUploadInterceptor} that receives the file, matched against its {@code name()}.
     *
     * @param interceptorName the interceptor name, empty for the default interceptor
     * @return this component
     */
    public J setInterceptorName(String interceptorName)
    {
        this.interceptorName = interceptorName;
        return (J) this;
    }

    public String getInterceptorName()
    {
        return interceptorName;
    }

    /**
     * The content types, type wildcards or extensions the browser should offer and the component accepts, in the format of
     * the HTML {@code accept} attribute ({@code image/*,.pdf}). The server applies its own list as well.
     *
     * @param accept the accepted types, null for any
     * @return this component
     */
    public J setAccept(String accept)
    {
        this.accept = accept;
        return (J) this;
    }

    public String getAccept()
    {
        return accept;
    }

    /**
     * The largest file the component sends, in bytes; larger files are rejected in the browser. The server enforces its
     * own limit independently ({@link AngularFileUploadSettings#maxFileSize()}).
     *
     * @param maxFileSize the limit in bytes, null for none
     * @return this component
     * @throws IllegalArgumentException if the limit is not positive
     */
    public J setMaxFileSize(Long maxFileSize)
    {
        if (maxFileSize != null && maxFileSize <= 0)
        {
            throw new IllegalArgumentException("The maximum file size must be positive, was " + maxFileSize);
        }
        this.maxFileSize = maxFileSize;
        return (J) this;
    }

    public Long getMaxFileSize()
    {
        return maxFileSize;
    }

    /**
     * Overrides the upload endpoint, {@code /angular-file-uploads} by default.
     *
     * @param uploadUrl the URL the file is posted to, null for the default route
     * @return this component
     */
    public J setUploadUrl(String uploadUrl)
    {
        this.uploadUrl = uploadUrl;
        return (J) this;
    }

    public String getUploadUrl()
    {
        return uploadUrl;
    }

    public InputFileType<?> getFileInput()
    {
        return fileInput;
    }

    public AngularFileUploadUI<?> getUi()
    {
        return ui;
    }

    @Override
    protected void init()
    {
        // The values are inputs of the generated component, set on the tag where the component is used
        addOverrideAttribute("componentId", componentId);
        if (interceptorName != null)
        {
            addOverrideAttribute("interceptorName", interceptorName);
        }
        if (accept != null)
        {
            addOverrideAttribute("accept", accept);
            fileInput.addAttribute("accept", accept);
        }
        if (maxFileSize != null)
        {
            addOverrideAttribute("[maxFileSize]", maxFileSize + "");
        }
        if (uploadUrl != null)
        {
            addOverrideAttribute("uploadUrl", uploadUrl);
        }
        super.init();
        if (fileInput != null)
        {
            add(fileInput);
            fileInput.addAttribute("#fileUpload" + fileInput.getID(), "");
            fileInput.removeAttribute("#" + getID());
        }
        if (ui != null)
        {
            add(ui);
        }
    }
}
