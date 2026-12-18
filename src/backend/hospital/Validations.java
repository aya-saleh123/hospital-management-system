package backend.hospital;

import exceptions.ValidationException;

import java.time.LocalDate;

public class Validations {

    public static String cleanSpaces(String text) {
        return text == null ? "" : text.trim().replaceAll("\\s+", " ");
    }

    // used for: person name, specialty, department name
    public static String validateName(String text) {
        String clean = cleanSpaces(text);

        if (clean.length() < 2 || clean.length() > 50) {
            throw new ValidationException("Name must be 2 to 50 characters.");
        }
        // Letters, with single spaces, hyphens or apostrophes between them and dots after them:
        // "Dr. Ahmed", "O'Brien", "Anne-Marie".
        if (!clean.matches("[\\p{L}\\p{M}]+\\.?([ '\u2019-][\\p{L}\\p{M}]+\\.?)*")) {
            throw new ValidationException("Name may contain only letters, spaces, dots, hyphens and apostrophes.");
        }
        return clean;
    }

    // used for: phone and emergency contact (exactly 11 digits)
    public static String validatePhone(String text) {
        String clean = text == null ? "" : text.replaceAll("[\\s-]", "");

        if (!clean.matches("[0-9]{11}")) {
            throw new ValidationException("Phone must be exactly 11 digits.");
        }
        return clean;
    }

    public static String validateAddress(String text) {
        String clean = cleanSpaces(text);

        if (clean.length() < 5 || clean.length() > 100) {
            throw new ValidationException("Address must be 5 to 100 characters.");
        }
        if (!clean.matches("[\\p{L}\\p{M}\\p{N} ,،./-]+")) {
            throw new ValidationException("Address has invalid characters.");
        }
        return clean;
    }

    public static LocalDate validateDateOfBirth(LocalDate date) {
        LocalDate today = LocalDate.now();

        if (date == null || date.isAfter(today) || date.isBefore(today.minusYears(130))) {
            throw new ValidationException("Date of birth is invalid.");
        }
        return date;
    }


    public static String validateId(String text) {
        String clean = text == null ? "" : text.trim();

        if (!clean.matches("[A-Za-z0-9-]{1,20}")) {
            throw new ValidationException("ID is invalid (no spaces or symbols).");
        }
        return clean;
    }

    public static double validateFee(double fee) {
        if (Double.isNaN(fee) || Double.isInfinite(fee)) {
            throw new ValidationException("Fee is not a valid number.");
        }
        if (fee <= 0) {
            throw new ValidationException("Fee must be greater than zero.");
        }
        if (fee > 99999.99) {
            throw new ValidationException("Fee is too large (max 99999.99).");
        }
        return fee;
    }

    public static int validateMinutes(int minutes) {
        if (minutes < 15 || minutes > 60) {
            throw new ValidationException("Duration must be 15 to 60 minutes.");
        }
        return minutes;
    }

    // 3 to 20 characters: letters, digits or underscore
    public static String validateUsername(String text) {
        String clean = text == null ? "" : text.trim();

        if (!clean.matches("\\w{3,20}")) {
            throw new ValidationException("Username must be 3 to 20 letters, digits or _.");
        }
        return clean;
    }

    public static String validatePassword(String text) {
        if (text == null || text.length() < 8 || text.contains(" ")) {
            throw new ValidationException("Password must be at least 8 characters, with no spaces.");
        }
        return text;
    }
}


