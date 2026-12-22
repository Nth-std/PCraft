import privacraft.LauncherFrame;
import javax.swing.*;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import javax.imageio.ImageIO;

public class Snapshot {
    public static void main(String[] args) throws Exception {
        final LauncherFrame[] f = new LauncherFrame[1];
        SwingUtilities.invokeAndWait(() -> f[0] = new LauncherFrame());
        Thread.sleep(1800);
        SwingUtilities.invokeAndWait(() -> {
            try {
                Dimension sz = f[0].getSize();
                BufferedImage img = new BufferedImage(sz.width, sz.height, BufferedImage.TYPE_INT_RGB);
                Graphics2D g = img.createGraphics();
                f[0].paintAll(g);
                g.dispose();
                ImageIO.write(img, "png", new File(args[0]));
            } catch (Exception e) { e.printStackTrace(); }
        });
        System.exit(0);
    }
}
