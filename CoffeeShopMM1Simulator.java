import javax.swing.*;
import java.awt.*;
import java.awt.geom.RoundRectangle2D;
import java.util.LinkedList;
import java.util.Queue;
import java.util.Random;

public class CoffeeShopMM1Simulator extends JFrame {

    // Simulation state
    private final Queue<Customer> queue = new LinkedList<>();
    private Customer currentCustomer = null;
    private final Random random = new Random();

    // Rates (customers per minute)
    private double arrivalRateLambda = 1.5; // lambda
    private double serviceRateMu = 2.0;     // mu

    // Time tracking (in simulated seconds)
    private double simTime = 0.0;
    private double nextArrivalTime = 0.0;
    private double serviceCompletionTime = Double.POSITIVE_INFINITY;
    private final double dt = 0.05; // 50ms per tick

    // Metrics
    private int totalServed = 0;
    private double totalWaitTime = 0.0;
    private double totalSystemTime = 0.0;
    private double areaNumInSystem = 0.0;
    private double serverBusyTime = 0.0;
    private int customerIdCounter = 1;

    // UI Components
    private final SimulationCanvas canvas;
    private final JLabel statsLabel;
    private final JLabel theoryLabel;
    private final JSlider lambdaSlider;
    private final JSlider muSlider;
    private final JButton toggleButton;
    private Timer timer;
    private boolean isRunning = false;

    private static class Customer {
        final int id;
        final double arrivalTime;
        final Color shirtColor;

        Customer(int id, double arrivalTime, Random rand) {
            this.id = id;
            this.arrivalTime = arrivalTime;
            Color[] palette = {
                new Color(52, 152, 219), new Color(231, 76, 60),
                new Color(46, 204, 113), new Color(155, 89, 182),
                new Color(241, 196, 15), new Color(230, 126, 34)
            };
            this.shirtColor = palette[rand.nextInt(palette.length)];
        }
    }

    public CoffeeShopMM1Simulator() {
        setTitle("Bean & Queue — M/M/1 Coffee Shop Simulator");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(900, 560);
        setLocationRelativeTo(null);
        setLayout(new BorderLayout(10, 10));

        // Top Control Panel
        JPanel controlPanel = new JPanel(new GridLayout(2, 1, 5, 5));
        controlPanel.setBorder(BorderFactory.createEmptyBorder(10, 15, 5, 15));

        JPanel slidersPanel = new JPanel(new GridLayout(1, 2, 20, 0));

        // Lambda Slider (Arrival Rate)
        JPanel lambdaPanel = new JPanel(new BorderLayout());
        JLabel lambdaTitle = new JLabel("Arrival Rate (λ): 1.50 customers/min");
        lambdaSlider = new JSlider(5, 45, 15); // 0.5 to 4.5
        lambdaSlider.addChangeListener(e -> {
            arrivalRateLambda = lambdaSlider.getValue() / 10.0;
            lambdaTitle.setText(String.format("Arrival Rate (λ): %.2f customers/min", arrivalRateLambda));
            updateTheoryLabel();
        });
        lambdaPanel.add(lambdaTitle, BorderLayout.NORTH);
        lambdaPanel.add(lambdaSlider, BorderLayout.CENTER);

        // Mu Slider (Service Rate)
        JPanel muPanel = new JPanel(new BorderLayout());
        JLabel muTitle = new JLabel("Barista Service Rate (μ): 2.00 customers/min");
        muSlider = new JSlider(5, 50, 20); // 0.5 to 5.0
        muSlider.addChangeListener(e -> {
            serviceRateMu = muSlider.getValue() / 10.0;
            muTitle.setText(String.format("Barista Service Rate (μ): %.2f customers/min", serviceRateMu));
            updateTheoryLabel();
        });
        muPanel.add(muTitle, BorderLayout.NORTH);
        muPanel.add(muSlider, BorderLayout.CENTER);

        slidersPanel.add(lambdaPanel);
        slidersPanel.add(muPanel);

        // Buttons
        JPanel buttonPanel = new JPanel(new FlowLayout(FlowLayout.CENTER, 15, 0));
        toggleButton = new JButton("Start Simulation");
        JButton resetButton = new JButton("Reset");

        toggleButton.addActionListener(e -> toggleSimulation());
        resetButton.addActionListener(e -> resetSimulation());

        buttonPanel.add(toggleButton);
        buttonPanel.add(resetButton);

        controlPanel.add(slidersPanel);
        controlPanel.add(buttonPanel);
        add(controlPanel, BorderLayout.NORTH);

        // Center Visual Canvas
        canvas = new SimulationCanvas();
        add(canvas, BorderLayout.CENTER);

        // Bottom Telemetry Panel
        JPanel bottomPanel = new JPanel(new GridLayout(2, 1, 5, 5));
        bottomPanel.setBorder(BorderFactory.createEmptyBorder(5, 15, 12, 15));
        bottomPanel.setBackground(new Color(245, 246, 250));

        statsLabel = new JLabel("Simulated — Time: 0.0m | Served: 0 | In Queue: 0 | Avg Wait (Wq): 0.00m | Utilization (ρ): 0.0%");
        statsLabel.setFont(new Font("SansSerif", Font.BOLD, 13));

        theoryLabel = new JLabel();
        theoryLabel.setFont(new Font("SansSerif", Font.PLAIN, 13));
        theoryLabel.setForeground(new Color(70, 70, 70));
        updateTheoryLabel();

        bottomPanel.add(statsLabel);
        bottomPanel.add(theoryLabel);
        add(bottomPanel, BorderLayout.SOUTH);

        resetSimulation();
    }

    // Generate exponentially distributed inter-event time in seconds
    private double nextExponentialSeconds(double ratePerMinute) {
        double ratePerSecond = ratePerMinute / 60.0;
        return -Math.log(1.0 - random.nextDouble()) / ratePerSecond;
    }

    private void toggleSimulation() {
        if (isRunning) {
            timer.stop();
            toggleButton.setText("Resume Simulation");
            isRunning = false;
        } else {
            // Run at 10x real-time speed so queue dynamics are easy to watch
            timer = new Timer(50, e -> stepSimulation(dt * 10));
            timer.start();
            toggleButton.setText("Pause Simulation");
            isRunning = true;
        }
    }

    private void resetSimulation() {
        if (timer != null) timer.stop();
        isRunning = false;
        toggleButton.setText("Start Simulation");

        queue.clear();
        currentCustomer = null;
        simTime = 0.0;
        totalServed = 0;
        totalWaitTime = 0.0;
        totalSystemTime = 0.0;
        areaNumInSystem = 0.0;
        serverBusyTime = 0.0;
        customerIdCounter = 1;

        nextArrivalTime = nextExponentialSeconds(arrivalRateLambda);
        serviceCompletionTime = Double.POSITIVE_INFINITY;

        updateStatsLabel();
        canvas.repaint();
    }

    private void stepSimulation(double deltaSeconds) {
        simTime += deltaSeconds;

        int numInSystem = queue.size() + (currentCustomer != null ? 1 : 0);
        areaNumInSystem += numInSystem * deltaSeconds;
        if (currentCustomer != null) {
            serverBusyTime += deltaSeconds;
        }

        // Check for new arrival
        if (simTime >= nextArrivalTime) {
            Customer incoming = new Customer(customerIdCounter++, simTime, random);
            if (currentCustomer == null) {
                currentCustomer = incoming;
                serviceCompletionTime = simTime + nextExponentialSeconds(serviceRateMu);
            } else {
                queue.add(incoming);
            }
            nextArrivalTime = simTime + nextExponentialSeconds(arrivalRateLambda);
        }

        // Check for service completion
        if (currentCustomer != null && simTime >= serviceCompletionTime) {
            totalServed++;
            totalSystemTime += (simTime - currentCustomer.arrivalTime);

            if (!queue.isEmpty()) {
                currentCustomer = queue.poll();
                totalWaitTime += (simTime - currentCustomer.arrivalTime);
                serviceCompletionTime = simTime + nextExponentialSeconds(serviceRateMu);
            } else {
                currentCustomer = null;
                serviceCompletionTime = Double.POSITIVE_INFINITY;
            }
        }

        updateStatsLabel();
        canvas.repaint();
    }

    private void updateStatsLabel() {
        double simMinutes = simTime / 60.0;
        double avgWaitMin = totalServed > 0 ? (totalWaitTime / totalServed) / 60.0 : 0.0;
        double avgSystemCount = simTime > 0 ? areaNumInSystem / simTime : 0.0;
        double utilization = simTime > 0 ? (serverBusyTime / simTime) * 100.0 : 0.0;

        statsLabel.setText(String.format(
            "Simulated — Time: %.1fm | Served: %d | Queue Length: %d | Avg Wait (Wq): %.2fm | Avg in Shop (L): %.2f | Utilization: %.1f%%",
            simMinutes, totalServed, queue.size(), avgWaitMin, avgSystemCount, utilization
        ));
    }

    private void updateTheoryLabel() {
        double rho = arrivalRateLambda / serviceRateMu;
        if (rho >= 1.0) {
            theoryLabel.setText(String.format(
                "Theoretical M/M/1 — Traffic Intensity (ρ = %.2f): UNSTABLE (λ ≥ μ, line will grow infinitely!)", rho
            ));
            theoryLabel.setForeground(new Color(192, 57, 43));
        } else {
            double L = rho / (1.0 - rho);
            double Wq = (rho / (serviceRateMu - arrivalRateLambda)); // in minutes
            theoryLabel.setText(String.format(
                "Theoretical Steady-State M/M/1 — Traffic Intensity (ρ): %.1f%% | Expected Avg Wait (Wq): %.2fm | Expected Avg in Shop (L): %.2f",
                rho * 100.0, Wq, L
            ));
            theoryLabel.setForeground(new Color(39, 174, 96));
        }
    }

    // Custom Canvas rendering the coffee shop counter and waiting line
    private class SimulationCanvas extends JPanel {
        @Override
        protected void paintComponent(Graphics g) {
            super.paintComponent(g);
            Graphics2D g2 = (Graphics2D) g;
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);

            int w = getWidth();
            int h = getHeight();

            // Floor background
            g2.setColor(new Color(250, 243, 235));
            g2.fillRect(0, 0, w, h);

            // Draw Counter & Espresso Machine on the left
            int counterX = 110;
            int counterY = h / 2 - 70;
            g2.setColor(new Color(111, 78, 55)); // Coffee brown
            g2.fill(new RoundRectangle2D.Double(counterX, counterY, 45, 140, 12, 12));

            g2.setColor(Color.WHITE);
            g2.setFont(new Font("SansSerif", Font.BOLD, 11));
            g2.drawString("COUNTER", counterX - 4, counterY - 8);

            // Draw Barista
            int baristaX = 50;
            int baristaY = h / 2 - 20;
            g2.setColor(new Color(44, 62, 80));
            g2.fillOval(baristaX, baristaY, 40, 40);
            g2.setColor(Color.WHITE);
            g2.drawString("Barista", baristaX + 2, baristaY + 24);

            // Status indicator above Barista
            if (currentCustomer != null) {
                g2.setColor(new Color(230, 126, 34));
                g2.drawString("Breving Order #" + currentCustomer.id + "...", 25, baristaY - 12);
            } else {
                g2.setColor(new Color(127, 140, 141));
                g2.drawString("Idle (Waiting)", 32, baristaY - 12);
            }

            // Draw Customer currently being served
            if (currentCustomer != null) {
                drawPerson(g2, counterX + 65, h / 2 - 20, currentCustomer, "Ordering");
            }

            // Draw Stanchion / Queue Line Guide
            int queueStartX = counterX + 135;
            g2.setColor(new Color(210, 200, 190));
            g2.setStroke(new BasicStroke(2, BasicStroke.CAP_BUTT, BasicStroke.JOIN_BEVEL, 0, new float[]{6}, 0));
            g2.drawLine(queueStartX, h / 2 + 28, w - 40, h / 2 + 28);

            // Draw Customers in Queue
            int idx = 0;
            int spacing = 52;
            for (Customer c : queue) {
                int cx = queueStartX + (idx * spacing);
                if (cx > w - 60) {
                    g2.setColor(Color.RED);
                    g2.setFont(new Font("SansSerif", Font.BOLD, 13));
                    g2.drawString("+" + (queue.size() - idx) + " more outside!", w - 145, h / 2 - 35);
                    break;
                }
                drawPerson(g2, cx, h / 2 - 20, c, "#" + c.id);
                idx++;
            }
        }

        private void drawPerson(Graphics2D g2, int x, int y, Customer c, String label) {
            // Body circle
            g2.setColor(c.shirtColor);
            g2.fillOval(x, y, 40, 40);
            g2.setColor(new Color(50, 50, 50));
            g2.drawOval(x, y, 40, 40);

            // ID inside circle
            g2.setColor(Color.WHITE);
            g2.setFont(new Font("SansSerif", Font.BOLD, 12));
            String idText = String.valueOf(c.id);
            FontMetrics fm = g2.getFontMetrics();
            g2.drawString(idText, x + (40 - fm.stringWidth(idText)) / 2, y + 25);

            // Label below
            g2.setColor(Color.DARK_GRAY);
            g2.setFont(new Font("SansSerif", Font.PLAIN, 11));
            g2.drawString(label, x + 2, y + 54);
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            new CoffeeShopMM1Simulator().setVisible(true);
        });
    }
}