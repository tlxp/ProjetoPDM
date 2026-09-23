import React from "react";
import { View, Text, FlatList, StyleSheet } from "react-native";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import type { RootStackParamList } from "../navigation";

type Props = NativeStackScreenProps<RootStackParamList, "RouteDetail">;

const MODE_LABEL: Record<string, string> = {
  WALK: "A pé",
  BUS: "Autocarro",
  METRO: "Metro",
  TRAIN: "Comboio",
};

export default function RouteDetailScreen({ route }: Props) {
  const { routeOption } = route.params;

  return (
    <View style={styles.container}>
      {/* TODO(Robalo): trocar por <RouteMap legs={routeOption.legs} /> quando o componente de mapa estiver pronto. */}
      <View style={styles.mapPlaceholder}>
        <Text style={styles.mapPlaceholderText}>Mapa do trajeto (a integrar)</Text>
      </View>

      <View style={styles.summary}>
        <Text style={styles.summaryText}>{routeOption.priceEuros.toFixed(2)} €</Text>
        <Text style={styles.summaryText}>{routeOption.durationMinutes} min</Text>
        <Text style={styles.summaryText}>Chegada {routeOption.arrivalTime}</Text>
      </View>

      <FlatList
        data={routeOption.legs}
        keyExtractor={(_, index) => String(index)}
        renderItem={({ item }) => (
          <View style={styles.step}>
            <Text style={styles.stepMode}>
              {MODE_LABEL[item.mode] ?? item.mode}
              {item.line ? ` ${item.line}` : ""}
            </Text>
            <Text style={styles.stepDetail}>
              {item.fromStop} ({item.departureTime}) → {item.toStop} ({item.arrivalTime})
            </Text>
          </View>
        )}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1 },
  mapPlaceholder: {
    height: 220,
    backgroundColor: "#e5e7eb",
    alignItems: "center",
    justifyContent: "center",
  },
  mapPlaceholderText: { color: "#6b7280" },
  summary: {
    flexDirection: "row",
    justifyContent: "space-around",
    padding: 16,
    borderBottomWidth: 1,
    borderBottomColor: "#e5e7eb",
  },
  summaryText: { fontWeight: "600" },
  step: { padding: 16, borderBottomWidth: 1, borderBottomColor: "#f3f4f6" },
  stepMode: { fontWeight: "600", marginBottom: 4 },
  stepDetail: { color: "#374151" },
});
