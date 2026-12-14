import { useMutation, useQuery, useQueryClient } from "@tanstack/react-query";
import { useNavigate } from "react-router-dom";
import * as authApi from "../clients/authApi";
import { useAuthStore } from "../store/authStore";
import type { UserResponse } from "../types/auth";

const initialAuth = useAuthStore.getState();
let pendingSessionEntryUserId =
  typeof window !== "undefined" &&
  !/^\/oauth2\/redirect\/?$/i.test(window.location.pathname) &&
  initialAuth.isAuthenticated &&
  initialAuth.accessToken
    ? initialAuth.user?.id
    : undefined;
let sessionEntryRequest: Promise<UserResponse> | undefined;

function loadCurrentUser(userId: number | undefined) {
  if (userId === undefined || userId !== pendingSessionEntryUserId) {
    return authApi.getCurrentUser();
  }

  // Keep the first profile request shared even if a token refresh changes the query key.
  sessionEntryRequest ??= authApi.getCurrentUser(true)
    .then((user) => {
      pendingSessionEntryUserId = undefined;
      return user;
    })
    .finally(() => {
      sessionEntryRequest = undefined;
    });
  return sessionEntryRequest;
}

export const authKeys = {
  all: ["auth"] as const,
  me: (accessToken: string | null) => ["auth", "me", accessToken] as const,
};
export function useCurrentUser() {
  const isAuthenticated = useAuthStore((s) => s.isAuthenticated);
  const accessToken = useAuthStore((s) => s.accessToken);
  const userId = useAuthStore((s) => s.user?.id);
  return useQuery({
    queryKey: authKeys.me(accessToken),
    queryFn: async () => {
      const user = await loadCurrentUser(userId);
      const currentAuth = useAuthStore.getState();
      if (currentAuth.accessToken && (!currentAuth.user || currentAuth.user.id === user.id)) {
        currentAuth.setUser(user);
      }
      return user;
    },
    enabled: isAuthenticated && !!accessToken,
    staleTime: 1000 * 60 * 5,
    retry: false,
  });
}
export function useLogout() {
  const clearAuth = useAuthStore((s) => s.clearAuth);
  const queryClient = useQueryClient();
  const navigate = useNavigate();
  return useMutation({
    mutationFn: () => authApi.logout(),
    onSettled: () => {
      clearAuth();
      queryClient.clear();
      navigate("/login");
    },
  });
}
