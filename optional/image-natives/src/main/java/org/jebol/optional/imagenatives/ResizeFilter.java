package org.jebol.optional.imagenatives;

import org.jebol.domain.value.Lists;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

enum ResizeFilter {

    POINT(0.0) {
        @Override
        double weigh(double distance) {
            return boxAt(distance);
        }
    },
    BOX(0.5) {
        @Override
        double weigh(double distance) {
            return boxAt(distance);
        }
    },
    TRIANGLE(1.0) {
        @Override
        double weigh(double distance) {
            return distance < 0.0
                    ? Math.max(0.0, 1.0 + distance)
                    : Math.max(0.0, 1.0 - distance);
        }
    },
    HERMITE(1.0) {
        @Override
        double weigh(double distance) {
            if (distance < -1.0 || distance >= 1.0) {
                return 0.0;
            }
            double away = Math.abs(distance);
            return (2.0 * away - 3.0) * away * away + 1.0;
        }
    },
    HANNING(1.0) {
        @Override
        double weigh(double distance) {
            return 0.5 + 0.5 * Math.cos(Math.PI * distance);
        }
    },
    HAMMING(1.0) {
        @Override
        double weigh(double distance) {
            return 0.54 + 0.46 * Math.cos(Math.PI * distance);
        }
    },
    BLACKMAN(1.0) {
        @Override
        double weigh(double distance) {
            return blackmanAt(distance);
        }
    },
    GAUSSIAN(1.25) {
        @Override
        double weigh(double distance) {
            return Math.exp(-2.0 * distance * distance) * Math.sqrt(2.0 / Math.PI);
        }
    },
    QUADRATIC(1.5) {
        @Override
        double weigh(double distance) {
            if (distance < -1.5 || distance >= 1.5) {
                return 0.0;
            }
            if (distance < -0.5) {
                return 0.5 * (distance + 1.5) * (distance + 1.5);
            }
            return distance < 0.5
                    ? 0.75 - distance * distance
                    : 0.5 * (distance - 1.5) * (distance - 1.5);
        }
    },
    CUBIC(2.0) {
        @Override
        double weigh(double distance) {
            if (distance < -2.0 || distance >= 2.0) {
                return 0.0;
            }
            double away = Math.abs(distance);
            return away < 1.0
                    ? (4.0 + away * away * (-6.0 + 3.0 * away)) / 6.0
                    : (2.0 - away) * (2.0 - away) * (2.0 - away) / 6.0;
        }
    },
    CATROM(2.0) {
        @Override
        double weigh(double distance) {
            if (distance < -2.0 || distance >= 2.0) {
                return 0.0;
            }
            double away = Math.abs(distance);
            return away < 1.0
                    ? 0.5 * (2.0 + away * away * (-5.0 + 3.0 * away))
                    : 0.5 * (4.0 + away * (-8.0 + away * (5.0 - away)));
        }
    },
    MITCHELL(2.0) {
        @Override
        double weigh(double distance) {
            if (distance < -2.0 || distance >= 2.0) {
                return 0.0;
            }
            double away = Math.abs(distance);
            return away < 1.0
                    ? MitchellCurve.nearAt(away)
                    : MitchellCurve.farAt(away);
        }
    },
    LANCZOS(3.0) {
        @Override
        double weigh(double distance) {
            if (distance < -3.0 || distance >= 3.0) {
                return 0.0;
            }
            double away = Math.abs(distance);
            return sincAt(away) * sincAt(away / 3.0);
        }
    },
    BESSEL(3.2383) {
        @Override
        double weigh(double distance) {
            return blackmanAt(distance / support()) * BesselFunction.scaledAt(distance);
        }
    },
    SINC(4.0) {
        @Override
        double weigh(double distance) {
            return blackmanAt(distance / support()) * sincAt(distance);
        }
    };

    private final double support;

    ResizeFilter(double support) {
        this.support = support;
    }

    abstract double weigh(double distance);

    double support() {
        return support;
    }

    static Optional<ResizeFilter> named(String name) {
        for (ResizeFilter filter : values()) {
            if (filter.name().equalsIgnoreCase(name)) {
                return Optional.of(filter);
            }
        }
        return Optional.empty();
    }

    static List<String> listNames() {
        return Arrays.stream(values())
                .map(filter -> filter.name().charAt(0) + filter.name().substring(1).toLowerCase(Locale.ROOT))
                .collect(Lists.snapshot());
    }

    private static double boxAt(double distance) {
        return distance >= -0.5 && distance < 0.5 ? 1.0 : 0.0;
    }

    private static double sincAt(double distance) {
        return distance == 0.0
                ? 1.0
                : Math.sin(Math.PI * distance) / (Math.PI * distance);
    }

    private static double blackmanAt(double distance) {
        return 0.42 + 0.5 * Math.cos(Math.PI * distance) + 0.08 * Math.cos(2 * Math.PI * distance);
    }

    private static final class MitchellCurve {

        private static final double B = 1.0 / 3.0;

        private static final double C = 1.0 / 3.0;

        private static final double[] NEAR = {
                (6.0 - 2.0 * B) / 6.0,
                (-18.0 + 12.0 * B + 6.0 * C) / 6.0,
                (12.0 - 9.0 * B - 6.0 * C) / 6.0};

        private static final double[] FAR = {
                (8.0 * B + 24.0 * C) / 6.0,
                (-12.0 * B - 48.0 * C) / 6.0,
                (6.0 * B + 30.0 * C) / 6.0,
                (-1.0 * B - 6.0 * C) / 6.0};

        private static double nearAt(double away) {
            return NEAR[0] + away * away * (NEAR[1] + away * NEAR[2]);
        }

        private static double farAt(double away) {
            return FAR[0] + away * (FAR[1] + away * (FAR[2] + away * FAR[3]));
        }
    }
}
