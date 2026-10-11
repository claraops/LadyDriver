import { useState } from "react";
import { useNavigate } from "react-router";
import { MapPin, Navigation, Phone, MessageCircle, AlertCircle, ChevronUp } from "lucide-react";

export function RideInProgress() {
  const navigate = useNavigate();
  const [showDetails, setShowDetails] = useState(false);

  const handleArrived = () => {
    navigate("/rating");
  };

  return (
    <div className="min-h-screen bg-gray-50 flex flex-col">
      {/* Map Placeholder */}
      <div className="flex-1 bg-gradient-to-b from-gray-200 to-gray-300 relative">
        {/* Route visualization */}
        <div className="absolute inset-0">
          {/* Current position */}
          <div className="absolute top-1/3 left-1/3 w-4 h-4 bg-[#1E88E5] rounded-full shadow-lg animate-pulse"></div>
          
          {/* Destination */}
          <div className="absolute bottom-1/3 right-1/3 w-10 h-10 bg-red-500 rounded-full flex items-center justify-center shadow-lg">
            <MapPin className="w-5 h-5 text-white" />
          </div>

          {/* Route line (simplified) */}
          <svg className="absolute inset-0 w-full h-full pointer-events-none">
            <path
              d="M 120 200 Q 200 250, 280 320"
              stroke="#1E88E5"
              strokeWidth="4"
              fill="none"
              strokeDasharray="10,5"
            />
          </svg>
        </div>

        {/* SOS Button */}
        <button className="absolute top-6 right-6 w-14 h-14 bg-red-500 rounded-full flex items-center justify-center shadow-lg hover:bg-red-600 transition-colors">
          <AlertCircle className="w-7 h-7 text-white" />
        </button>

        {/* ETA Card */}
        <div className="absolute top-6 left-6 bg-white rounded-2xl px-4 py-3 shadow-lg">
          <p className="text-sm text-gray-600">Arrivée dans</p>
          <p className="text-2xl font-bold text-[#1E88E5]">8 min</p>
          <p className="text-xs text-gray-500 mt-1">2.3 km restants</p>
        </div>
      </div>

      {/* Bottom Sheet */}
      <div className="bg-white rounded-t-3xl shadow-2xl">
        {/* Drag Handle */}
        <button
          onClick={() => setShowDetails(!showDetails)}
          className="w-full py-2 flex justify-center"
        >
          <div className="w-12 h-1.5 bg-gray-300 rounded-full"></div>
        </button>

        <div className="px-6 pb-6">
          {/* Quick Actions */}
          <div className="flex gap-3 mb-4">
            <button className="flex-1 bg-[#1E88E5] text-white py-3 rounded-full flex items-center justify-center gap-2 hover:bg-[#1565C0] transition-colors">
              <Phone className="w-5 h-5" />
              <span className="font-medium">Appeler</span>
            </button>
            <button className="flex-1 bg-gray-100 text-gray-900 py-3 rounded-full flex items-center justify-center gap-2 hover:bg-gray-200 transition-colors">
              <MessageCircle className="w-5 h-5" />
              <span className="font-medium">Message</span>
            </button>
          </div>

          {/* Driver Info Compact */}
          <div className="flex items-center gap-3 mb-4">
            <div className="w-12 h-12 bg-gradient-to-br from-[#1E88E5] to-[#1565C0] rounded-full flex items-center justify-center">
              <span className="text-white font-semibold">SL</span>
            </div>
            <div className="flex-1">
              <h3 className="font-semibold text-gray-900">Sarah Leroy</h3>
              <p className="text-sm text-gray-600">Renault Clio • AB-123-CD</p>
            </div>
            <button
              onClick={() => setShowDetails(!showDetails)}
              className="text-[#1E88E5] p-2"
            >
              <ChevronUp className={`w-5 h-5 transition-transform ${showDetails ? "" : "rotate-180"}`} />
            </button>
          </div>

          {/* Expandable Details */}
          {showDetails && (
            <div className="space-y-4 border-t border-gray-200 pt-4">
              {/* Trip Route */}
              <div className="flex items-start gap-3">
                <div className="flex flex-col items-center pt-1">
                  <div className="w-3 h-3 bg-[#1E88E5] rounded-full"></div>
                  <div className="w-0.5 h-12 bg-gray-300 my-1"></div>
                  <div className="w-3 h-3 bg-red-500 rounded-full"></div>
                </div>
                <div className="flex-1 space-y-3">
                  <div>
                    <p className="text-sm text-gray-500">Départ</p>
                    <p className="font-medium text-gray-900">123 Rue de la Paix</p>
                  </div>
                  <div>
                    <p className="text-sm text-gray-500">Destination</p>
                    <p className="font-medium text-gray-900">Tour Eiffel</p>
                  </div>
                </div>
              </div>

              {/* Price */}
              <div className="bg-[#1E88E5]/5 rounded-xl p-4 flex justify-between items-center">
                <span className="text-gray-700 font-medium">Prix de la course</span>
                <span className="text-2xl font-bold text-[#1E88E5]">€8.50</span>
              </div>
            </div>
          )}

          {/* Complete Trip Button */}
          <button
            onClick={handleArrived}
            className="w-full bg-green-500 text-white py-4 rounded-full font-semibold text-lg shadow-lg hover:bg-green-600 transition-colors mt-4"
          >
            Terminer la course
          </button>
        </div>
      </div>
    </div>
  );
}
