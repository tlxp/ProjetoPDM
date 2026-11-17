import React, { useState } from "react";
import { View, Text, TextInput, Pressable, StyleSheet } from "react-native";
import * as Location from "expo-location";
import type { NativeStackScreenProps } from "@react-navigation/native-stack";
import type { RootStackParamList } from "../navigation";

type Props = NativeStackScreenProps<RootStackParamList, "Search">;

export default function SearchScreen({ navigation }: Props) {
  const [origin, setOrigin] = useState("");
  const [destination, setDestination] = useState("");
  const [locationError, setLocationError] = useState<string | null>(null);

  async function useCurrentLocation() {
    const { status } = await Location.requestForegroundPermissionsAsync();
    if (status !== "granted") {
      setLocationError("Permissão de localização negada. Escreve a origem manualmente.");
      return;
    }
    setLocationError(null);
    // TODO(Robalo): reverse geocoding das coordenadas para um texto legível.
    setOrigin("Localização atual");
  }

  function handleSearch() {
    if (!origin || !destination) return;
    navigation.navigate("Results", { origin, destination });
  }

  return (
    <View style={styles.container}>
      <Text style={styles.title}>Para onde vamos?</Text>

      <TextInput
        style={styles.input}
        placeholder="Origem"
        value={origin}
        onChangeText={setOrigin}
      />
      <Pressable onPress={useCurrentLocation}>
        <Text style={styles.link}>Usar localização atual</Text>
      </Pressable>
      {locationError && <Text style={styles.error}>{locationError}</Text>}

      <TextInput
        style={styles.input}
        placeholder="Destino"
        value={destination}
        onChangeText={setDestination}
      />

      <Pressable
        style={[styles.button, (!origin || !destination) && styles.buttonDisabled]}
        onPress={handleSearch}
        disabled={!origin || !destination}
      >
        <Text style={styles.buttonText}>Procurar rotas</Text>
      </Pressable>
    </View>
  );
}

const styles = StyleSheet.create({
  container: { flex: 1, padding: 24, justifyContent: "center", gap: 12 },
  title: { fontSize: 24, fontWeight: "600", marginBottom: 16 },
  input: {
    borderWidth: 1,
    borderColor: "#ccc",
    borderRadius: 8,
    padding: 12,
    fontSize: 16,
  },
  link: { color: "#2563eb", marginBottom: 8 },
  error: { color: "#dc2626", marginBottom: 8 },
  button: {
    backgroundColor: "#2563eb",
    borderRadius: 8,
    padding: 14,
    alignItems: "center",
    marginTop: 12,
  },
  buttonDisabled: { backgroundColor: "#93c5fd" },
  buttonText: { color: "white", fontWeight: "600", fontSize: 16 },
});
