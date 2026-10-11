import { useEffect } from "react";
import { useNavigate } from "react-router";
import { MapPin, Navigation, Loader2 } from "lucide-react";

export function SearchingDriver() {
  const navigate = useNavigate();

  useEffect(() => {
    // Simulate finding a driver after 3 seconds
    const timer = setTimeout(() => {
      navigate("/driver-info");
    }, 3000);

    return () => clearTimeout(timer);
  }, [navigate]);

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Map Placeholder */}
      <div className="flex-1 bg-gradient-to-b from-gray-200 to-gray-300 relative">
        <div className="absolute inset-0 flex items-center justify-center">
          <div className="text-center">
            <div className="w-20 h-20 bg-white rounded-full flex items-center justify-center mx-auto mb-4 shadow-lg">
              <Loader2 className="w-10 h-10 text-[#1E88E5] animate-spin" />
            </div>
            <p className="text-gray-700 font-medium">
              Recherche d'une chauffeur...
            </p>
          </div>
        </div>

        {/* Route markers */}
        <div className="absolute top-20 left-1/4 w-10 h-10 bg-[#1E88E5] rounded-full flex items-center justify-center shadow-lg">
          <Navigation className="w-5 h-5 text-white" />
        </div>
        <div className="absolute bottom-32 right-1/4 w-10 h-10 bg-red-500 rounded-full flex items-center justify-center shadow-lg">
          <MapPin className="w-5 h-5 text-white" />
        </div>
      </div>

      {/* Bottom Card */}
      <div className="bg-white rounded-t-3xl shadow-2xl px-6 py-6">
        <div className="space-y-4">
          {/* Trip Info */}
          <div className="flex items-start gap-3">
            <div className="flex flex-col items-center pt-1">
              <div className="w-3 h-3 bg-[#1E88E5] rounded-full"></div>
              <div className="w-0.5 h-12 bg-gray-300 my-1"></div>
              <div className="w-3 h-3 bg-red-500 rounded-full"></div>
            </div>
            <div className="flex-1 space-y-3">
              <div>
                <p className="text-sm text-gray-500">Départ</p>
                <p className="font-medium text-gray-900">Ma position actuelle</p>
              </div>
              <div>
                <p className="text-sm text-gray-500">Destination</p>
                <p className="font-medium text-gray-900">Tour Eiffel</p>
              </div>
            </div>
          </div>

          {/* Price & Time */}
          <div className="bg-[#1E88E5]/5 rounded-xl p-4 flex justify-between items-center">
            <div>
              <p className="text-sm text-gray-600">Durée estimée</p>
              <p className="text-lg font-semibold text-gray-900">12 min</p>
            </div>
            <div className="text-right">
              <p className="text-sm text-gray-600">Prix</p>
              <p className="text-lg font-semibold text-[#1E88E5]">€8.50</p>
            </div>
          </div>

          {/* Cancel Button */}
          <button
            onClick={() => navigate("/home")}
            className="w-full py-3 text-gray-600 font-medium hover:text-gray-900"
          >
            Annuler
          </button>
        </div>
      </div>
    </div>
  );
}
