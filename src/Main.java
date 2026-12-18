import exceptions.DataFileException;
import exceptions.PersistenceException;
import gui.AppContext;
import gui.LoginFrame;
import gui.Theme;

import javax.swing.JOptionPane;
import javax.swing.SwingUtilities;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

public class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            Theme.install();
            AppContext context = openData();
            if (context != null) new LoginFrame(context).setVisible(true);
        });
    }

    /** Opens the data. A damaged file does not end the program: the user may set it aside and continue. */
    private static AppContext openData() {
        while (true) {
            try {
                return new AppContext();
            } catch (DataFileException damaged) {
                if (!setAside(damaged.getFile())) return null;
            } catch (PersistenceException | RuntimeException e) {
                e.printStackTrace();
                JOptionPane.showMessageDialog(null, "CareFlow could not start: " + e.getMessage(),
                        "Startup error", JOptionPane.ERROR_MESSAGE);
                return null;
            }
        }
    }

    private static boolean setAside(Path file) {
        Object[] options = {"Set the file aside and continue", "Exit"};
        int answer = JOptionPane.showOptionDialog(null,
                "The data file \"" + file.getFileName() + "\" is damaged and cannot be read.\n\n"
                        + "If you have a backup of the data folder, choose Exit and restore it.\n"
                        + "Otherwise CareFlow can rename the damaged file (it is kept, not deleted) and start\n"
                        + "with an empty list for that part. Records in other files that refer to the missing\n"
                        + "ones will show IDs instead of names.",
                "Damaged data file", JOptionPane.DEFAULT_OPTION, JOptionPane.WARNING_MESSAGE, null, options, options[1]);
        if (answer != 0) return false;
        String stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"));
        try {
            Files.move(file, file.resolveSibling(file.getFileName() + ".damaged-" + stamp));
            return true;
        } catch (IOException e) {
            JOptionPane.showMessageDialog(null, "The file could not be renamed: " + e.getMessage(),
                    "Startup error", JOptionPane.ERROR_MESSAGE);
            return false;
        }
    }
}
