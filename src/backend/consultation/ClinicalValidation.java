package backend.consultation;

import exceptions.ValidationException;

public final class ClinicalValidation {

    private ClinicalValidation() { }   // only static helpers, never instantiated

    private static String clean(String text) {
        return text == null ? "" : text.trim().replaceAll("[ \\t]+", " ");
    }

    public static String requireText(String text, String label, int maxLength) {
        String clean = clean(text);
        if (clean.isEmpty()) {
            throw new ValidationException(label + " is required.");
        }
        if (clean.length() > maxLength) {
            throw new ValidationException(label + " must be at most " + maxLength + " characters.");
        }
        return clean;
    }

    public static String optionalText(String text, String label, int maxLength) {
        String clean = clean(text);
        if (clean.length() > maxLength) {
            throw new ValidationException(label + " must be at most " + maxLength + " characters.");
        }
        return clean;
    }

    public static int requireInRange(int value, String label, int min, int max) {
        if (value < min || value > max) {
            throw new ValidationException(label + " must be between " + min + " and " + max + ".");
        }
        return value;
    }

    public static double requireInRange(double value, String label, double min, double max) {
        if (Double.isNaN(value) || Double.isInfinite(value) || value < min || value > max) {
            throw new ValidationException(label + " must be between " + min + " and " + max + ".");
        }
        return value;
    }

    public static int requirePositive(int value, String label) {
        if (value <= 0) {
            throw new ValidationException(label + " must be greater than zero.");
        }
        return value;
    }
}
