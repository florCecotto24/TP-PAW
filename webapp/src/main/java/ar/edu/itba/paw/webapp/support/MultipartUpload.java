package ar.edu.itba.paw.webapp.support;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface MultipartUpload {

    Kind value();

    enum Kind {
        CAR_PUBLISH,
        CAR_PICTURE,
        CHAT_MESSAGE,
        REVIEW
    }
}
