import React, { useMemo, useRef, useEffect } from "react";
import { StyleSheet, View } from "react-native";
import MapView, { Marker, Polyline } from "react-native-maps";
import type { RouteLeg, TransportMode } from "../types/route";

const MODE_COLOR: Record<TransportMode, string> = {
  WALK: "#6b7280",
  BUS: "#2563eb",
  METRO: "#eab308",
  TRAIN: "#16a34a",
};

interface Props {
  legs: RouteLeg[];
}

// Recebe as legs de uma rota e desenha automaticamente linha (cor por modo) + marcadores + zoom ao trajeto.
export default function RouteMap({ legs }: Props) {
  const mapRef = useRef<MapView>(null);

  const allPoints = useMemo(
    () => legs.flatMap((leg) => leg.path.map((point) => ({ latitude: point.lat, longitude: point.lng }))),
    [legs]
  );

  useEffect(() => {
    if (allPoints.length > 0) {
      mapRef.current?.fitToCoordinates(allPoints, {
        edgePadding: { top: 60, right: 60, bottom: 60, left: 60 },
        animated: true,
      });
    }
  }, [allPoints]);

  return (
    <View style={styles.container}>
      <MapView ref={mapRef} style={styles.map}>
        {legs.map((leg, index) => (
          <Polyline
            key={index}
            coordinates={leg.path.map((point) => ({ latitude: point.lat, longitude: point.lng }))}
            strokeColor={MODE_COLOR[leg.mode]}
            strokeWidth={4}
          />
        ))}

        {legs.map((leg, index) => (
          <React.Fragment key={index}>
            <Marker
              coordinate={{ latitude: leg.path[0]?.lat ?? 0, longitude: leg.path[0]?.lng ?? 0 }}
              title={leg.fromStop}
              description={leg.departureTime}
              pinColor={MODE_COLOR[leg.mode]}
            />
            {index === legs.length - 1 && (
              <Marker
                coordinate={{
                  latitude: leg.path[leg.path.length - 1]?.lat ?? 0,
                  longitude: leg.path[leg.path.length - 1]?.lng ?? 0,
                }}
                title={leg.toStop}
                description={leg.arrivalTime}
              />
            )}
          </React.Fragment>
        ))}
      </MapView>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
  map: { flex: 1 },
});
