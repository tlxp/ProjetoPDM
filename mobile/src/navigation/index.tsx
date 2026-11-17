import React from "react";
import { NavigationContainer } from "@react-navigation/native";
import { createNativeStackNavigator } from "@react-navigation/native-stack";
import SearchScreen from "../screens/SearchScreen";
import ResultsScreen from "../screens/ResultsScreen";
import RouteDetailScreen from "../screens/RouteDetailScreen";
import type { RouteOption } from "../types/route";

export type RootStackParamList = {
  Search: undefined;
  Results: { origin: string; destination: string };
  RouteDetail: { routeOption: RouteOption };
};

const Stack = createNativeStackNavigator<RootStackParamList>();

export default function RootNavigator() {
  return (
    <NavigationContainer>
      <Stack.Navigator initialRouteName="Search">
        <Stack.Screen name="Search" component={SearchScreen} options={{ title: "Procurar" }} />
        <Stack.Screen name="Results" component={ResultsScreen} options={{ title: "Opções de rota" }} />
        <Stack.Screen
          name="RouteDetail"
          component={RouteDetailScreen}
          options={{ title: "Detalhe da rota" }}
        />
      </Stack.Navigator>
    </NavigationContainer>
  );
}
