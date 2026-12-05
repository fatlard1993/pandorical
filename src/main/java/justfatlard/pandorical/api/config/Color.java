package justfatlard.pandorical.api.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** An int field holding a colour as ARGB, edited as one; with {@code alpha} its transparency too. */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Color {
	boolean alpha() default false;
}
