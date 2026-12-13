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

	/**
	 * The defaults this field had before, as JSON text ({@code "8"}, {@code "0.2"}, {@code "true"}): a
	 * file written whole by an older Pandorical, holding one of them, was never chosen, and reads as
	 * today's default. Files are now written with only what differs from the defaults, so a default
	 * changed from here on needs nothing here.
	 */
	String[] was() default {};
}
