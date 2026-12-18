package gui;

import exceptions.ValidationException;

import java.text.NumberFormat;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;
import java.util.Locale;

/** Turns values into text for people, and typed text into values with understandable errors. */
public final class Fmt {
    private Fmt() { }

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("EEE d MMM yyyy", Locale.ENGLISH);
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("EEE d MMM yyyy, HH:mm", Locale.ENGLISH);
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HH:mm");
    private static final DateTimeFormatter TYPED_TIME = DateTimeFormatter.ofPattern("H:mm");

    public static String date(LocalDate d) { return d == null ? "" : d.format(DATE); }
    public static String dateTime(LocalDateTime t) { return t == null ? "" : t.format(DATE_TIME); }
    public static String time(LocalTime t) { return t == null ? "" : t.format(TIME); }
    public static String time(LocalDateTime t) { return t == null ? "" : t.format(TIME); }

    public static String money(double amount) {
        NumberFormat f = NumberFormat.getNumberInstance(Locale.ENGLISH);
        f.setMinimumFractionDigits(2);
        f.setMaximumFractionDigits(2);
        return "EGP " + f.format(amount);
    }

    /** IN_PROGRESS -> "In progress" */
    public static String words(Object constant) {
        if (constant == null) return "";
        String text = constant.toString().replace('_', ' ').toLowerCase(Locale.ENGLISH);
        if (text.equals("ecg")) return "ECG";
        return text.isEmpty() ? "" : Character.toUpperCase(text.charAt(0)) + text.substring(1);
    }

    public static double parseMoney(String text, String label) {
        return parseDecimal(text, label, "for example 300 or 99.50");
    }

    public static double parseDecimal(String text, String label, String example) {
        String clean = text.trim();
        if (clean.isEmpty()) throw new ValidationException(label + " is required.");
        if (!clean.matches("-?\\d+(\\.\\d+)?")) throw new ValidationException(label + " must be a number, " + example + ".");
        return Double.parseDouble(clean);
    }

    public static int parseInt(String text, String label) {
        String clean = text.trim();
        if (clean.isEmpty()) throw new ValidationException(label + " is required.");
        if (!clean.matches("-?\\d{1,9}")) throw new ValidationException(label + " must be a whole number.");
        return Integer.parseInt(clean);
    }

    /** Accepts 9:00 as well as 09:00. */
    public static LocalTime parseTime(String text, String label) {
        try {
            return LocalTime.parse(text.trim(), TYPED_TIME);
        } catch (DateTimeParseException e) {
            throw new ValidationException(label + " must look like 09:00 (24-hour clock).");
        }
    }

    public static LocalDate parseDate(String text, String label) {
        try {
            return LocalDate.parse(text.trim());
        } catch (DateTimeParseException e) {
            throw new ValidationException(label + " must be a real date written as YYYY-MM-DD.");
        }
    }
}
