package general;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Random;

public class ClusterReductor
{
	private Instance _instance;
	private Map<Cluster,Double> _solution;

	private static Random _random = new Random(0);
	private static int _attempts = 10;
	
	public ClusterReductor(Instance instance, Map<Cluster,Double> solution)
	{
		_instance = instance;
		_solution = solution;
	}
	
	public static Map<Cluster,Double> reduce(Instance instance, Map<Cluster,Double> solution)
	{
		return new ClusterReductor(instance, solution).reduce();
	}
	
	public Map<Cluster,Double> reduce()
	{
		ArrayList<ArrayList<Cluster>> clusters = new ArrayList<ArrayList<Cluster>>();
		
		for(int i=0; i<_instance.getClasses(); ++i)
		{
			final int ip = i;
			clusters.add(new ArrayList<Cluster>(_solution.keySet().stream().filter(c -> c.getClassID() == ip).toList()));
		}

		int best = Integer.MAX_VALUE;
		Map<Cluster,Double> ret = new HashMap<Cluster,Double>();
		
		for(int j=0; j<_attempts; ++j)
		{
			for(int i=0; i<_instance.getClasses(); ++i)
				Collections.shuffle(clusters.get(i), _random);
			
			Map<Cluster, Double> current = reduce(clusters);
			int obj = new Solution(current.keySet()).misclassified(_instance);
			
			if( obj < best )
			{
				best = obj;
				ret = current;
			}
		}
		
		return ret;
	}

	public Map<Cluster,Double> reduce(ArrayList<ArrayList<Cluster>> clusters)
	{
		Map<Cluster,Double> ret = new HashMap<Cluster,Double>();

		for(ArrayList<Cluster> clustersClass: clusters)
		for(Cluster cluster: clustersClass)
			ret.put(reduce(cluster, ret), _solution.get(cluster));
		
		return ret;
	}
	
	private Cluster reduce(Cluster cluster, Map<Cluster,Double> solution)
	{
		// Sort points in ascending distance to the cluster border
		ArrayList<Point> points = new ArrayList<Point>(cluster.getPoints());
		Map<Point,Double> dist = distanceToBorder(cluster);
		Collections.sort(points, (i,j) -> (int)Math.signum(dist.get(i) - dist.get(j)));

		// Construct a cluster by removing points covered by other clusters
		Cluster ret = new Cluster();
		for(Point point: points) if( covered(point, solution) == false )
			ret.add(point);

		return ret;
	}
	
	private Map<Point,Double> distanceToBorder(Cluster cluster)
	{
		Map<Point,Double> ret = new HashMap<Point,Double>();
		
		for(Point point: cluster.getPoints())
			ret.put(point, distanceToBorder(point,cluster));
		
		return ret;
	}
	
	private double distanceToBorder(Point point, Cluster cluster)
	{
		double ret = Double.MAX_VALUE;
		
		for(int t=0; t<point.getDimension(); ++t)
		{
			double toMin = Math.abs(point.get(t) - cluster.min(t));
			double toMax = Math.abs(point.get(t) - cluster.max(t));
			
			ret = Math.min(ret, Math.min(toMin, toMax));
		}

		return ret;
	}
	
	private boolean covered(Point point, Map<Cluster,Double> solution)
	{
		return solution.keySet().stream().anyMatch(c -> c.getClassID() == point.getClassID() && c.covers(point, -0.0001)); // Including the borders
	}
	
	public static void setAttempts(int value)
	{
		_attempts = value;
	}
}
