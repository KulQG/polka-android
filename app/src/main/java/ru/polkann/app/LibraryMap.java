package ru.polkann.app;

import android.app.ActivityManager;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.PointF;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.maplibre.android.MapLibre;
import org.maplibre.android.camera.CameraPosition;
import org.maplibre.android.camera.CameraUpdateFactory;
import org.maplibre.android.geometry.LatLng;
import org.maplibre.android.geometry.LatLngBounds;
import org.maplibre.android.maps.MapLibreMap;
import org.maplibre.android.maps.MapLibreMapOptions;
import org.maplibre.android.maps.MapView;
import org.maplibre.android.maps.Style;
import org.maplibre.android.style.expressions.Expression;
import org.maplibre.android.style.layers.CircleLayer;
import org.maplibre.android.style.layers.FillLayer;
import org.maplibre.android.style.layers.LineLayer;
import org.maplibre.android.style.layers.SymbolLayer;
import org.maplibre.android.style.sources.GeoJsonOptions;
import org.maplibre.android.style.sources.GeoJsonSource;
import org.maplibre.geojson.Feature;
import org.maplibre.geojson.FeatureCollection;
import org.maplibre.geojson.Point;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Consumer;

import static org.maplibre.android.style.expressions.Expression.get;
import static org.maplibre.android.style.layers.PropertyFactory.*;

final class LibraryMap extends FrameLayout {
    private static final String POINTS = "polka-libraries";
    private static final String CLUSTERS = "polka-clusters";
    private static final LatLng CITY = new LatLng(56.3150, 44.0059);
    private final int PURPLE, GREEN, RING, CLUSTER;
    private final String styleUri;
    private final boolean dark;

    static final class Marker {
        final Catalog.Library library;
        final int count;

        Marker(Catalog.Library library, int count) {
            this.library = library;
            this.count = count;
        }
    }

    private List<Marker> markers = Collections.emptyList();
    private List<Marker> fitPending;
    private Integer selected;
    private Consumer<List<Marker>> onTap = items -> {};
    private MapView view;
    private MapLibreMap map;
    private GeoJsonSource source;
    private boolean running;
    private boolean unsupported;
    private final TextView message;

    LibraryMap(Context context) {
        super(context);
        dark = (getResources().getConfiguration().uiMode & Configuration.UI_MODE_NIGHT_MASK)
            == Configuration.UI_MODE_NIGHT_YES;
        styleUri = "https://tiles.openfreemap.org/styles/" + (dark ? "dark" : "positron");
        PURPLE = context.getColor(R.color.map_purple);
        GREEN = context.getColor(R.color.map_green);
        RING = context.getColor(R.color.map_ring);
        CLUSTER = context.getColor(R.color.map_cluster);
        setBackgroundColor(context.getColor(R.color.map_canvas));
        message = new TextView(context);
        message.setTextColor(context.getColor(R.color.muted));
        message.setTextSize(13);
        message.setText("Загружаем карту…");
        message.setGravity(android.view.Gravity.CENTER);
        addView(message, new FrameLayout.LayoutParams(-1, -1));
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateLifecycle();
    }

    @Override protected void onVisibilityChanged(View changed, int visibility) {
        super.onVisibilityChanged(changed, visibility);
        if (message != null) updateLifecycle();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (message != null) updateLifecycle();
    }

    private void updateLifecycle() {
        if (!isAttachedToWindow()) return;
        if (isShown() && getWindowVisibility() == VISIBLE) {
            if (view == null && !unsupported) createMap();
            if (view == null) return;
            if (!running) {
                running = true;
                view.onStart();
                view.onResume();
            }
        } else {
            pauseMap();
        }
    }

    private void pauseMap() {
        if (!running) return;
        view.onPause();
        view.onStop();
        running = false;
    }

    @Override protected void onDetachedFromWindow() {
        pauseMap();
        if (view != null) {
            view.onDestroy();
            removeView(view);
            view = null;
            map = null;
            source = null;
        }
        super.onDetachedFromWindow();
    }

    private void createMap() {
        ActivityManager manager = getContext().getSystemService(ActivityManager.class);
        if (manager == null || manager.getDeviceConfigurationInfo().reqGlEsVersion < 0x30000) {
            unsupported = true;
            message.setText("Для карты нужен OpenGL ES 3.0. Адреса доступны в списке.");
            return;
        }
        MapLibre.getInstance(getContext());
        MapLibreMapOptions options = MapLibreMapOptions.createFromAttributes(getContext(), null)
            .logoEnabled(false).attributionEnabled(false).compassEnabled(false)
            .camera(new CameraPosition.Builder().target(CITY).zoom(11).build())
            .minZoomPreference(9).maxZoomPreference(18);
        view = new MapView(getContext(), options);
        addView(view, 0, new FrameLayout.LayoutParams(-1, -1));
        view.onCreate(null);
        view.addOnDidFailLoadingMapListener(error -> {
            message.setText("Не удалось загрузить карту. Адреса доступны в списке.");
            message.setVisibility(VISIBLE);
        });
        view.getMapAsync(ready -> {
            if (view == null) return;
            map = ready;
            ready.getUiSettings().setTiltGesturesEnabled(false);
            ready.getUiSettings().setRotateGesturesEnabled(false);
            ready.addOnMapClickListener(this::handleTap);
            ready.setStyle(new Style.Builder().fromUri(styleUri), this::styleLoaded);
        });
    }

    private void styleLoaded(Style style) {
        message.setVisibility(GONE);
        for (org.maplibre.android.style.layers.Layer layer : style.getLayers()) {
            if (dark && layer.getId().toLowerCase(java.util.Locale.ROOT).contains("water")) {
                if (layer instanceof FillLayer water) water.setProperties(fillColor(0xff24374b));
                if (layer instanceof LineLayer waterway) waterway.setProperties(lineColor(0xff24374b));
            }
            if (!(layer instanceof SymbolLayer symbol)) continue;
            if (dark) symbol.setProperties(textColor(0xffacabba), textHaloColor(0xff17191c), textHaloWidth(1.2f));
            var label = symbol.getTextField();
            if (label.isExpression() && label.getExpression().toString().contains("\"name\"")) {
                symbol.setProperties(textField(Expression.coalesce(get("name:ru"), get("name"), get("name_en"))));
            }
        }
        source = new GeoJsonSource(POINTS, new GeoJsonOptions()
            .withCluster(true).withClusterRadius(37).withClusterMaxZoom(17));
        style.addSource(source);
        Expression grouped = Expression.has("point_count");
        CircleLayer dots = new CircleLayer("polka-dots", POINTS).withProperties(
            circleColor(Expression.toColor(get("fill"))), circleRadius(Expression.toNumber(get("radius"))),
            circleStrokeColor(RING), circleStrokeWidth(2f));
        dots.setFilter(Expression.not(grouped));
        style.addLayer(dots);
        SymbolLayer counts = new SymbolLayer("polka-available-counts", POINTS).withProperties(
            textField(get("label")), textFont(new String[]{"Noto Sans Bold"}), textSize(12f), textColor(Color.WHITE),
            textAllowOverlap(false), textIgnorePlacement(true));
        counts.setFilter(Expression.not(grouped));
        style.addLayer(counts);
        CircleLayer clusters = new CircleLayer(CLUSTERS, POINTS).withProperties(
            circleColor(CLUSTER), circleRadius(16f), circleStrokeColor(RING), circleStrokeWidth(2f));
        clusters.setFilter(grouped);
        style.addLayer(clusters);
        SymbolLayer clusterLabels = new SymbolLayer("polka-cluster-labels", POINTS).withProperties(
            textField(Expression.concat(Expression.literal("+"), Expression.toString(get("point_count")))),
            textFont(new String[]{"Noto Sans Bold"}), textSize(12f), textColor(Color.WHITE),
            textAllowOverlap(true), textIgnorePlacement(true));
        clusterLabels.setFilter(grouped);
        style.addLayer(clusterLabels);
        updateMarkers();
        if (fitPending != null) fit(fitPending);
    }

    private boolean handleTap(LatLng touched) {
        if (map == null) return false;
        PointF tap = map.getProjection().toScreenLocation(touched);
        if (source != null) {
            List<Feature> clusters = map.queryRenderedFeatures(tap, CLUSTERS);
            if (!clusters.isEmpty() && clusters.get(0).geometry() instanceof Point cluster) {
                int zoom = source.getClusterExpansionZoom(clusters.get(0));
                if (zoom > 0) {
                    map.animateCamera(CameraUpdateFactory.newLatLngZoom(
                        new LatLng(cluster.latitude(), cluster.longitude()), zoom), 290);
                    return true;
                }
            }
        }
        float radius = 20 * getResources().getDisplayMetrics().density;
        List<Marker> hits = new ArrayList<>();
        for (Marker marker : markers) {
            PointF point = map.getProjection().toScreenLocation(position(marker));
            if (Math.hypot(point.x - tap.x, point.y - tap.y) <= radius) hits.add(marker);
        }
        if (hits.isEmpty()) return false;
        onTap.accept(hits);
        return true;
    }

    void setMarkers(List<Marker> items, Integer selectedId) {
        markers = items;
        selected = selectedId;
        updateMarkers();
    }

    private void updateMarkers() {
        if (source == null) return;
        List<Feature> features = new ArrayList<>();
        for (Marker marker : markers) {
            Feature point = Feature.fromGeometry(Point.fromLngLat(marker.library.longitude, marker.library.latitude));
            boolean highlighted = selected != null && selected == marker.library.id;
            int color = marker.count > 0 ? GREEN : PURPLE;
            point.addStringProperty("fill", String.format(java.util.Locale.ROOT, "#%06X", color & 0xFFFFFF));
            point.addNumberProperty("radius", marker.count > 0 ? 13 : highlighted ? 11 : 7);
            point.addStringProperty("label", marker.count == 0 ? "" : marker.count > 99 ? "99+" : String.valueOf(marker.count));
            features.add(point);
        }
        source.setGeoJson(FeatureCollection.fromFeatures(features));
    }

    void setMarkerAction(Consumer<List<Marker>> action) { onTap = action; }

    void zoomBy(int steps) {
        if (map != null) map.animateCamera(CameraUpdateFactory.zoomBy(steps), 210);
    }

    void fit(List<Marker> items) {
        if (items.isEmpty()) return;
        if (map == null || source == null || getWidth() == 0 || getHeight() == 0) {
            fitPending = new ArrayList<>(items);
            return;
        }
        fitPending = null;
        LatLng first = position(items.get(0));
        boolean singleLocation = true;
        LatLngBounds.Builder builder = new LatLngBounds.Builder();
        for (Marker marker : items) {
            LatLng position = position(marker);
            builder.include(position);
            singleLocation &= Math.abs(position.getLatitude() - first.getLatitude()) < .00015
                && Math.abs(position.getLongitude() - first.getLongitude()) < .00015;
        }
        if (singleLocation) map.animateCamera(CameraUpdateFactory.newLatLngZoom(first, 15), 280);
        else {
            int padding = Math.min(getWidth(), getHeight()) / 7;
            map.animateCamera(CameraUpdateFactory.newLatLngBounds(builder.build(), padding), 280);
        }
    }

    @Override protected void onSizeChanged(int width, int height, int previousWidth, int previousHeight) {
        super.onSizeChanged(width, height, previousWidth, previousHeight);
        if (fitPending != null) post(() -> { if (fitPending != null) fit(fitPending); });
    }

    private static LatLng position(Marker marker) {
        return new LatLng(marker.library.latitude, marker.library.longitude);
    }
}
