import { useNavigate } from "react-router";
import { MapPin, Navigation, Star, Phone, MessageCircle, Car } from "lucide-react";

export function DriverInfo() {
  const navigate = useNavigate();

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Map Placeholder */}
      <div className="flex-1 bg-gradient-to-b from-gray-200 to-gray-300 relative">
        {/* Route markers */}
        <div className="absolute top-20 left-1/4 w-10 h-10 bg-[#1E88E5] rounded-full flex items-center justify-center shadow-lg">
          <Navigation className="w-5 h-5 text-white" />
        </div>
        <div className="absolute bottom-48 right-1/4 w-10 h-10 bg-red-500 rounded-full flex items-center justify-center shadow-lg">
          <MapPin className="w-5 h-5 text-white" />
        </div>

        {/* Driver arriving indicator */}
        <div className="absolute top-1/2 left-1/2 -translate-x-1/2 -translate-y-1/2">
          <div className="relative">
            <Car className="w-12 h-12 text-[#1E88E5]" />
            <div className="absolute -top-8 left-1/2 -translate-x-1/2 bg-white px-3 py-1 rounded-full shadow-md whitespace-nowrap">
              <p className="text-sm font-medium text-gray-900">2 min</p>
            </div>
          </div>
        </div>
      </div>

      {/* Bottom Card */}
      <div className="bg-white rounded-t-3xl shadow-2xl px-6 py-6">
        {/* Arrival Time */}
        <div className="text-center mb-6">
          <p className="text-sm text-gray-600 mb-1">Arrivée dans</p>
          <p className="text-3xl font-bold text-[#1E88E5]">2 min</p>
        </div>

        {/* Driver Info */}
        <div className="bg-gray-50 rounded-2xl p-4 mb-4">
          <div className="flex items-center gap-4 mb-4">
            <div className="w-16 h-16 bg-gradient-to-br from-[#1E88E5] to-[#1565C0] rounded-full flex items-center justify-center flex-shrink-0">
              <span className="text-white text-2xl font-semibold">SL</span>
            </div>
            <div className="flex-1">
              <h3 className="text-lg font-semibold text-gray-900">Sarah Leroy</h3>
              <div className="flex items-center gap-2 mt-1">
                <div className="flex items-center gap-1">
                  <Star className="w-4 h-4 text-yellow-400 fill-yellow-400" />
                  <span className="font-medium text-gray-900">4.9</span>
                </div>
                <span className="text-gray-400">•</span>
                <span className="text-gray-600">324 courses</span>
              </div>
            </div>
            <div className="flex gap-2">
              <button className="w-10 h-10 bg-[#1E88E5] rounded-full flex items-center justify-center hover:bg-[#1565C0] transition-colors">
                <Phone className="w-5 h-5 text-white" />
              </button>
              <button className="w-10 h-10 bg-[#1E88E5] rounded-full flex items-center justify-center hover:bg-[#1565C0] transition-colors">
                <MessageCircle className="w-5 h-5 text-white" />
              </button>
            </div>
          </div>

          {/* Vehicle Info */}
          <div className="flex items-center justify-between pt-4 border-t border-gray-200">
            <div>
              <p className="text-sm text-gray-600">Véhicule</p>
              <p className="font-medium text-gray-900">Renault Clio</p>
            </div>
            <div className="text-right">
              <p className="text-sm text-gray-600">Plaque</p>
              <p className="font-medium text-gray-900">AB-123-CD</p>
            </div>
            <div className="text-right">
              <p className="text-sm text-gray-600">Couleur</p>
              <p className="font-medium text-gray-900">Blanche</p>
            </div>
          </div>
        </div>

        {/* Trip Details */}
        <div className="space-y-3 mb-4">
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
            <div className="text-right">
              <p className="text-sm text-gray-600">Prix</p>
              <p className="text-lg font-semibold text-[#1E88E5]">€8.50</p>
            </div>
          </div>
        </div>

        {/* Action Button */}
        <button
          onClick={() => navigate("/ride")}
          className="w-full bg-[#1E88E5] text-white py-4 rounded-full font-semibold text-lg shadow-lg hover:bg-[#1565C0] transition-colors"
        >
          Commencer le trajet
        </button>

        {/* Cancel Button */}
        <button
          onClick={() => navigate("/home")}
          className="w-full py-3 text-gray-600 font-medium hover:text-gray-900 mt-2"
        >
          Annuler la course
        </button>
      </div>
    </div>
  );
}
