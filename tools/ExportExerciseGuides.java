import com.xieqinglin.fitness.domain.*;
import java.awt.*;
import java.awt.geom.*;
import java.awt.image.BufferedImage;
import java.nio.file.*;
import java.util.List;
import javax.imageio.*;
import javax.imageio.metadata.*;
import javax.imageio.stream.ImageOutputStream;

/** Exports the app's actual pose model as standalone animated GIFs. Uses only JDK 17. */
public final class ExportExerciseGuides {
    private static final Color BODY = new Color(0x18243E), BLUE = new Color(0x3159D9), GREEN = new Color(0x6AA6A0);
    private static void line(Graphics2D g, GuidePoint a, GuidePoint b, Color color, float width) {
        g.setColor(color);
        g.setStroke(new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(new Line2D.Float(a.getX(), a.getY(), b.getX(), b.getY()));
    }
    private static void limb(Graphics2D g, List<GuidePoint> points, Color color) {
        for (int i = 1; i < points.size(); i++) line(g, points.get(i - 1), points.get(i), color, 9);
    }
    private static BufferedImage frame(GuideMotion motion, float phase) {
        BufferedImage image = new BufferedImage(600, 390, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.scale(1.5, 1.5);
            g.setColor(new Color(0xF3F5F9)); g.fillRect(0, 0, 400, 260);
            line(g, new GuidePoint(18, 242), new GuidePoint(382, 242), new Color(0xDCE2EC), 2);
            GuidePose p = ExerciseGuidesKt.guidePose(motion, phase);
            limb(g, p.getLeftLeg(), GREEN); limb(g, p.getLeftArm(), GREEN);
            line(g, p.getShoulder(), p.getHip(), BODY, 13);
            line(g, p.getShoulder(), p.getHead(), BODY, 7);
            limb(g, p.getRightLeg(), BLUE); limb(g, p.getRightArm(), BLUE);
            g.setColor(BODY); g.setStroke(new BasicStroke(6));
            g.draw(new Ellipse2D.Float(p.getHead().getX() - 12, p.getHead().getY() - 12, 24, 24));
        } finally { g.dispose(); }
        return image;
    }
    private static IIOMetadataNode node(IIOMetadataNode parent, String name) {
        IIOMetadataNode child = new IIOMetadataNode(name); parent.appendChild(child); return child;
    }
    public static void main(String[] args) throws Exception {
        if (args.length != 1) throw new IllegalArgumentException("Pass the output directory");
        Path output = Path.of(args[0]); Files.createDirectories(output);
        for (ExerciseGuide guide : ExerciseGuides.INSTANCE.getAll()) {
            String file = guide.getMotion().name().toLowerCase(java.util.Locale.ROOT).replace('_', '-') + ".gif";
            ImageWriter writer = ImageIO.getImageWritersBySuffix("gif").next();
            try (ImageOutputStream stream = ImageIO.createImageOutputStream(output.resolve(file).toFile())) {
                writer.setOutput(stream); writer.prepareWriteSequence(null);
                int frames = 80;
                int delay = Math.max(2, Math.round(guide.getCycleMillis() / (frames * 10f)));
                for (int i = 0; i < frames; i++) {
                    BufferedImage image = frame(guide.getMotion(), i / (float) frames);
                    ImageWriteParam params = writer.getDefaultWriteParam();
                    IIOMetadata metadata = writer.getDefaultImageMetadata(ImageTypeSpecifier.createFromRenderedImage(image), params);
                    IIOMetadataNode root = (IIOMetadataNode) metadata.getAsTree("javax_imageio_gif_image_1.0");
                    IIOMetadataNode control = node(root, "GraphicControlExtension");
                    control.setAttribute("disposalMethod", "none"); control.setAttribute("userInputFlag", "FALSE");
                    control.setAttribute("transparentColorFlag", "FALSE"); control.setAttribute("delayTime", Integer.toString(delay));
                    control.setAttribute("transparentColorIndex", "0");
                    if (i == 0) {
                        IIOMetadataNode app = node(node(root, "ApplicationExtensions"), "ApplicationExtension");
                        app.setAttribute("applicationID", "NETSCAPE"); app.setAttribute("authenticationCode", "2.0");
                        app.setUserObject(new byte[] {1, 0, 0});
                    }
                    metadata.setFromTree("javax_imageio_gif_image_1.0", root);
                    writer.writeToSequence(new IIOImage(image, null, metadata), params);
                }
                writer.endWriteSequence();
            } finally { writer.dispose(); }
            System.out.println(output.resolve(file));
        }
    }
}
