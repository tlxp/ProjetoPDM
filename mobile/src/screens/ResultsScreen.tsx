import React, { useEffect, useState } from "react";
import { View, Text, FlatList, Pressable, ActivityIndicator, StyleSheet } from "react-native";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import type { RootStackParamList } from "../navigation";
import { searchRoutes } from "../services/api";
import type { RouteOption, SortCriterion } from "../types/route";

type Props = NativeStackScreenProps<RootStackParamList, "Results">;

const SORT_OPTIONS: { key: SortCriterion; label: string }[] = [
  { key: "PRICE", label: "Mais barato" },
  { key: "DURATION", label: "Mais rápido" },
  { key: "ARRIVAL", label: "Chega mais cedo" },
];

export default function ResultsScreen({ route, navigation }: Props) {
  const { origin, destination } = route.params;
  const [sortBy, setSortBy] = useState<SortCriterion>("DURATION");
  const [options, setOptions] = useState<RouteOption[]>([]);
  const [loading, setLoading] = useState(true);
  const [error, setError] = useState<string | null>(null);

  useEffect(() => {
    setLoading(true);
    setError(null);
    // TODO(Robalo): substituir strings de origem/destino por coordenadas via geocoding.
    searchRoutes({
      origin: { lat: 0, lng: 0 },
      destination: { lat: 0, lng: 0 },
      sortBy,
    })
      .then((response) => setOptions(response.options))
      .catch(() => setError("Não foi possível obter rotas. Tenta novamente."))
      .finally(() => setLoading(false));
  }, [sortBy]);

  return (
    <View style={styles.container}>
      <Text style={styles.subtitle}>
        {origin} → {destination}
      </Text>

      <View style={styles.filters}>
        {SORT_OPTIONS.map((option) => (
          <Pressable
            key={option.key}
            style={[styles.filterChip, sortBy === option.key && styles.filterChipActive]}
            onPress={() => setSortBy(option.key)}
          >
            <Text style={sortBy === option.key ? styles.filterTextActive : styles.filterText}>
              {option.label}
            </Text>
          </Pressable>
        ))}
      </View>

      {loading && <ActivityIndicator style={styles.centered} size="large" />}
      {error && <Text style={styles.error}>{error}</Text>}
      {!loading && !error && options.length === 0 && (
        <Text style={styles.empty}>Sem rotas encontradas para este trajeto.</Text>
      )}

      <FlatList
        data={options}
        keyExtractor={(item) => item.id}
        renderItem={({ item }) => (
          <Pressable
            style={styles.card}
            onPress={() => navigation.navigate("RouteDetail", { routeOption: item })}
          >
            <Text style={styles.cardPrice}>{item.priceEuros.toFixed(2)} €</Text>
            <Text style={styles.cardDuration}>{item.durationMinutes} min</Text>
            <Text style={styles.cardArrival}>Chegada: {item.arrivalTime}</Text>
            <Text style={styles.cardTransfers}>
              {item.transfers === 0 ? "Sem transbordos" : `${item.transfers} transbordo(s)`}
            </Text>
          </Pressable>
        )}
      />
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 16 },
  subtitle: { fontSize: 16, fontWeight: "500", marginBottom: 12 },
  filters: { flexDirection: "row", gap: 8, marginBottom: 16 },
  filterChip: {
    borderWidth: 1,
    borderColor: "#2563eb",
    borderRadius: 16,
    paddingHorizontal: 12,
    paddingVertical: 6,
  },
  filterChipActive: { backgroundColor: "#2563eb" },
  filterText: { color: "#2563eb" },
  filterTextActive: { color: "white" },
  centered: { marginTop: 24 },
  error: { color: "#dc2626", marginTop: 12 },
  empty: { color: "#666", marginTop: 12 },
  card: {
    borderWidth: 1,
    borderColor: "#e5e7eb",
    borderRadius: 12,
    padding: 16,
    marginBottom: 12,
    gap: 4,
  },
  cardPrice: { fontSize: 18, fontWeight: "700" },
  cardDuration: { fontSize: 14, color: "#374151" },
  cardArrival: { fontSize: 14, color: "#374151" },
  cardTransfers: { fontSize: 13, color: "#6b7280" },
});
