package justfatlard.pandorical.api.config;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * What a config field is called on the page and what it says under that. A field without one is
 * still a setting, labelled from its name: {@code showHealth} reads as "Show health".
 */
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.FIELD)
public @interface Entry {
	String label() default "";

	String description() default "";
}
