import React from "react";
import { describe, expect, it, vi, beforeEach } from "vitest";
import { render, screen, waitFor } from "@testing-library/react";
import userEvent from "@testing-library/user-event";
import { QueryClient, QueryClientProvider } from "@tanstack/react-query";
import { AxiosError, AxiosHeaders } from "axios";
import { PublicBookingForm } from "@/components/PublicBookingForm";
import { api } from "@/lib/api";

vi.mock("@/lib/api", async () => {
  const actual = await vi.importActual<typeof import("@/lib/api")>("@/lib/api");
  return {
    ...actual,
    api: {
      get: vi.fn(),
      post: vi.fn(),
    },
  };
});

function renderWithQuery(ui: React.ReactElement) {
  const client = new QueryClient({
    defaultOptions: {
      queries: { retry: false },
      mutations: { retry: false },
    },
  });
  return render(<QueryClientProvider client={client}>{ui}</QueryClientProvider>);
}

describe("PublicBookingForm conflict handling", () => {
  beforeEach(() => {
    vi.clearAllMocks();
  });

  it("shows conflict UI banner when booking POST returns HTTP 409", async () => {
    const mockedGet = vi.mocked(api.get);
    const mockedPost = vi.mocked(api.post);

    mockedGet.mockImplementation(async (url: string) => {
      if (url.includes("/resources")) {
        return {
          data: [
            {
              id: "res-1",
              name: "Conference Room A",
              type: "ROOM",
              capacity: 8,
              description: "Main room",
              active: true,
              staffIds: [],
              createdAt: "2026-12-22T00:00:00Z",
              updatedAt: "2026-12-22T00:00:00Z",
            },
          ],
        };
      }
      return {
        data: [
          {
            startAt: "2026-12-25T10:00:00Z",
            endAt: "2026-12-25T11:00:00Z",
            available: true,
          },
        ],
      };
    });

    const conflictError = new AxiosError(
      "Request failed with status code 409",
      "ERR_BAD_REQUEST",
      undefined,
      undefined,
      {
        status: 409,
        statusText: "Conflict",
        headers: {},
        config: { headers: new AxiosHeaders() },
        data: {
          code: "BOOKING_CONFLICT",
          message: "This resource is already booked for the requested start time.",
          details: {},
        },
      }
    );
    mockedPost.mockRejectedValueOnce(conflictError);

    const user = userEvent.setup();
    renderWithQuery(<PublicBookingForm tenantSlug="acme" />);

    const slotButton = await screen.findByRole("button", { name: "10:00 UTC" });
    await user.click(slotButton);

    await user.type(screen.getByLabelText("Full name"), "Jane Doe");
    await user.type(screen.getByLabelText("Email address"), "jane@example.com");
    await user.click(screen.getByRole("button", { name: "Confirm Booking" }));

    const alert = await screen.findByTestId("booking-conflict-banner");
    await waitFor(() => {
      expect(alert).toHaveAttribute("role", "alert");
      expect(alert).toHaveTextContent(/Conflict 409/i);
      expect(alert).toHaveTextContent(/already booked/i);
    });
  });
});
